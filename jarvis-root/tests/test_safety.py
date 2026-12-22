"""Safety limits: what the tools must refuse, whatever the model or the config says."""
import json, os, tempfile, unittest
from pathlib import Path
from unittest import mock

os.environ.setdefault("JARVIS_ROOT_HOME", tempfile.mkdtemp())
from jarvis_root import caps, config as C, events, mcp_server, root, sentinel


def cfg(**over):
    return mock.patch.object(C, "load", return_value={**C.DEFAULTS, **over})


class Protected(unittest.TestCase):
    def refuses(self, fn, *a):
        with mock.patch.object(caps, "sh", return_value="") as sh:
            self.assertIn("refused", fn(*a))
        for c in sh.call_args_list:  # only read-only lookups may have run
            self.assertNotRegex(c.args[0], r"force-stop|disable-user|pm revoke|kill -9")

    def test_essential_apps_cannot_be_frozen(self):
        for p in ("com.android.settings", "com.google.android.gms", "com.termux.boot",
                  "com.arcreactor.launcher", "com.android.providers.contacts", "me.weishu.kernelsu",
                  "com.resukisu.resukisu", "com.openjarvis.hud"):
            self.refuses(caps.app_action, "freeze", p)

    def test_essential_app_permissions_cannot_be_revoked(self):
        self.refuses(caps.grant_permission, "com.termux", "android.permission.CAMERA", False)

    def test_config_cannot_remove_builtin_protection(self):
        with cfg(protected=[]):
            self.refuses(caps.app_action, "force_stop", "com.android.systemui")

    def test_config_can_add_protection(self):
        with cfg(protected=["com.bank.app"]):
            self.refuses(caps.app_action, "freeze", "com.bank.app")

    def test_current_launcher_and_keyboard_are_protected(self):
        out = "com.fancy.home/.Main\ncom.fancy.keys/.Ime"
        for p in ("com.fancy.home", "com.fancy.keys"):
            with mock.patch.object(caps, "sh", return_value=out) as sh:
                self.assertIn("refused", caps.app_action("freeze", p))
                self.assertEqual(sh.call_count, 1)

    def test_system_uid_process_cannot_be_killed(self):
        with mock.patch.object(caps, "sh", return_value="1000\nsome.vendor.daemon") as sh:
            self.assertIn("refused", caps.kill_process(4321))
            self.assertEqual(sh.call_count, 1)

    def test_openjarvis_running_under_python_cannot_be_killed(self):
        with mock.patch.object(caps, "sh", return_value="10200\npython3 /home/x/bin/jarvis serve") as sh:
            self.assertIn("refused", caps.kill_process(4321))
            self.assertEqual(sh.call_count, 1)

    def test_anything_running_in_termux_cannot_be_killed(self):
        # A local model is often the busiest process on the phone.
        with mock.patch.object(caps, "sh", return_value="10200\nllama-server -m x.gguf"), \
             mock.patch.object(caps, "termux_uid", return_value=10200):
            self.assertIn("refused", caps.kill_process(4321))

    def test_ordinary_app_can_be_killed(self):
        with mock.patch.object(caps, "sh", side_effect=["10150\ncom.game.heavy", "", ""]) as sh:
            self.assertIn("killed", caps.kill_process(4321))
            self.assertIn("kill -9 4321", sh.call_args.args[0])


class Inputs(unittest.TestCase):
    def test_package_name_with_trailing_newline_rejected(self):
        with self.assertRaises(ValueError):
            caps.app_action("info", "com.good.app\n")

    def test_permission_with_trailing_newline_rejected(self):
        with self.assertRaises(ValueError):
            caps.grant_permission("com.good.app", "android.permission.CAMERA\n")

    def test_only_ordinary_app_permissions_can_be_granted(self):
        for p in ("android.permission.WRITE_SECURE_SETTINGS", "android.permission.READ_LOGS", "CAMERA"):
            with mock.patch.object(caps, "sh", return_value="") as sh, self.assertRaises(ValueError):
                caps.grant_permission("com.good.app", p)
            sh.assert_not_called()

    def test_termux_cannot_be_given_more_permissions(self):
        with mock.patch.object(caps, "sh", return_value="") as sh:
            self.assertIn("refused", caps.grant_permission("com.termux", "android.permission.CAMERA"))
        sh.assert_not_called()

    def test_screenshot_only_writes_pngs_under_sdcard(self):
        for p in ("/data/adb/x.png", "/sdcard/../data/x.png", "/sdcard/a.sh", "/sdcard/a.png\n"):
            with mock.patch.object(caps, "sh") as sh, self.assertRaises(ValueError):
                caps.screenshot(p)
            sh.assert_not_called()

    def test_clear_cache_does_not_follow_a_symlinked_cache_dir(self):
        with mock.patch.object(caps, "sh", return_value="10150") as sh:
            caps.app_action("clear_cache", "com.good.app")
        self.assertIn("! -L", sh.call_args.args[0])
        self.assertEqual(sh.call_args.kwargs["user"], 10150)   # and not as root

    def test_string_false_means_false(self):
        with mock.patch.object(caps, "set_toggle", return_value="x") as t:
            mcp_server.call_tool("toggle", {"name": "wifi", "on": "false"})
        t.assert_called_with("wifi", False)

    def test_string_false_means_revoke(self):
        with mock.patch.object(caps, "grant_permission", return_value="x") as g:
            mcp_server.call_tool("app_permission", {"package": "a.b", "permission": "p", "grant": "false"})
        g.assert_called_with("a.b", "p", False)


class RootShell(unittest.TestCase):
    def test_off_by_default(self):
        with cfg(), mock.patch.object(caps, "sh") as sh:
            self.assertIn("disabled", caps.root_shell("id"))
        sh.assert_not_called()

    def test_only_json_true_enables_it(self):
        with cfg(allow_root_shell="false"), mock.patch.object(caps, "sh") as sh:
            self.assertIn("disabled", caps.root_shell("id"))
        sh.assert_not_called()

    def test_broken_config_leaves_it_off_and_reports_error(self):
        p = C.HOME / "config.json"
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text('{"allow_root_shell": true,,}')
        self.addCleanup(p.unlink)
        c = C.load()
        self.assertIs(c["allow_root_shell"], False)
        self.assertIn("config.json", c["_error"])

    def test_non_object_config_does_not_crash(self):
        p = C.HOME / "config.json"
        p.write_text("[]")
        self.addCleanup(p.unlink)
        self.assertIn("_error", C.load())


class Execution(unittest.TestCase):
    def test_root_commands_never_use_termux_programs_or_libraries(self):
        with mock.patch.dict(os.environ, {"LD_PRELOAD": "/x.so", "LD_LIBRARY_PATH": "/lib", "KEEP": "1",
                                          "PATH": "/data/data/com.termux/files/usr/bin"}):
            e = root.clean_env()
        self.assertNotIn("LD_PRELOAD", e)
        self.assertNotIn("LD_LIBRARY_PATH", e)
        self.assertEqual(e["KEEP"], "1")
        self.assertTrue(e["PATH"].startswith("/system/bin:"))
        self.assertNotIn("termux", e["PATH"])

    def test_failed_action_is_reported_as_an_error(self):
        with mock.patch.object(root, "run", return_value=(1, "", "Permission denied")):
            r = mcp_server.call_tool("toggle", {"name": "wifi", "on": True})
        self.assertTrue(r["isError"])
        self.assertIn("Permission denied", r["content"][0]["text"])

    def test_status_survives_garbage_from_the_phone(self):
        with mock.patch.object(caps, "sh", return_value="su: request was denied sorry"):
            json.dumps(caps.system_status())

    def test_backup_stays_private_and_failed_backup_is_an_error(self):
        self.assertFalse(C.DEFAULTS["backup"]["dest"].startswith("/sdcard"))
        with mock.patch.object(root, "run", return_value=(1, "", "no space")), \
             self.assertRaises(root.RootError):
            caps.backup_now()


class SentinelGuards(unittest.TestCase):
    def setUp(self):
        for f in Path(C.HOME).glob("*.json*"):
            f.unlink()
        self.t = [1_000_000.0]
        self.s = sentinel.Sentinel(cfg=C.load(), now=lambda: self.t[0])
        p = mock.patch.multiple(caps, **{k: mock.DEFAULT for k in (
            "notify", "set_toggle", "set_brightness", "cpu_governor", "kill_process", "top_processes")})
        self.m = p.start()
        self.addCleanup(p.stop)

    def test_unknown_battery_level_does_nothing(self):
        with mock.patch.object(caps, "sh", return_value="Permission denied"):
            b = caps.battery()
        self.s.rule_battery(b)
        self.m["set_toggle"].assert_not_called()
        self.m["set_brightness"].assert_not_called()

    def test_empty_app_list_is_not_treated_as_everything_removed(self):
        with mock.patch.object(caps, "list_packages", side_effect=[["a.b"], [], ["a.b"]]):
            for _ in range(3):
                self.s.rule_apps()
        self.m["notify"].assert_not_called()

    def test_thermal_moves_on_when_first_hog_is_refused(self):
        self.m["cpu_governor"].return_value = {"current": ["powersave"]}
        self.m["top_processes"].return_value = [
            {"pid": 5000, "cpu": 90, "name": "vendor.thing"}, {"pid": 6000, "cpu": 80, "name": "com.game"}]
        self.m["kill_process"].side_effect = ["refused: x", "killed 6000 (com.game)"]
        self.s.rule_thermal({"cpu_max_c": 80})
        self.assertEqual(self.m["kill_process"].call_count, 2)

    def test_stopping_puts_battery_saver_and_governor_back(self):
        self.s.state.update(auto_saver=True, throttled=True, normal_governor="walt")
        self.s.release()
        self.m["set_toggle"].assert_called_with("battery_saver", False)
        self.m["cpu_governor"].assert_called_with("walt")

    def test_alerts_once_when_keeper_stops(self):
        home = Path(tempfile.mkdtemp())
        (home / ".jarvis-root").mkdir()
        (home / ".jarvis-root/keeper.heartbeat").write_text("1")
        os.utime(home / ".jarvis-root/keeper.heartbeat", (1, 1))
        p = mock.patch.object(C, "TERMUX_HOME", home); p.start(); self.addCleanup(p.stop)
        self.t[0] += 1000
        self.s.rule_keeper(); self.s.rule_keeper()
        self.assertEqual(self.m["notify"].call_count, 1)

    def test_alerts_once_when_the_tool_server_is_not_ours(self):
        (C.HOME / "mcp-token").write_text("tok")
        with mock.patch.object(sentinel.ports, "state", return_value="other"):
            for _ in range(5):
                self.s.rule_tools()
        self.assertEqual(self.m["notify"].call_count, 1)

    def test_ipv6_mapped_loopback_is_not_exposed(self):
        tcp = "h\n 0: 0000000000000000FFFF00000100007F:1F40 0:0 0A 0:0 00:0 0 10200\n"
        with mock.patch.object(caps, "sh", side_effect=[tcp, ""]):
            self.assertTrue(caps.listening_ports()[0]["loopback_only"])

    def test_events_from_both_writers_are_merged_in_order(self):
        # The sentinel and the tool server are separate programs.
        with mock.patch.object(events, "WRITER", "sentinel"):
            events.log("info", "first")
        events.log("tool", "second")
        self.assertEqual([e["msg"] for e in events.recent(5)], ["first", "second"])
        self.assertEqual(len(list(C.HOME.glob("events-*.jsonl"))), 2)


if __name__ == "__main__":
    unittest.main()
