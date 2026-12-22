import json, os, subprocess, sys, tempfile, unittest
from unittest import mock
from pathlib import Path

os.environ.setdefault("JARVIS_ROOT_HOME", tempfile.mkdtemp())
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from jarvis_root import caps, events, sentinel, config as C

ROOT = str(Path(__file__).resolve().parents[1])

class MCPProtocol(unittest.TestCase):
    def rpc(self, msgs):
        inp = "\n".join(json.dumps(m) for m in msgs) + "\n"
        out = subprocess.run([sys.executable, "-m", "jarvis_root.mcp_server"], input=inp,
                             capture_output=True, text=True, cwd=ROOT,
                             env={**os.environ, "PYTHONPATH": ROOT}).stdout
        return [json.loads(l) for l in out.splitlines()]

    def test_handshake_list_call(self):
        r = self.rpc([
            {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-06-18"}},
            {"jsonrpc": "2.0", "method": "notifications/initialized"},
            {"jsonrpc": "2.0", "id": 2, "method": "tools/list"},
            {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "root_shell", "arguments": {"cmd": "id"}}},
            {"jsonrpc": "2.0", "id": 4, "method": "nope"},
        ])
        self.assertEqual([x["id"] for x in r], [1, 2, 3, 4])  # notification got no reply
        self.assertEqual(r[0]["result"]["serverInfo"]["name"], "jarvis-root")
        names = {t["name"] for t in r[1]["result"]["tools"]}
        self.assertTrue({"system_status", "security_audit", "app_control", "sentinel_events"} <= names)
        self.assertIn("disabled", r[2]["result"]["content"][0]["text"])
        self.assertEqual(r[3]["error"]["code"], -32601)

class Safety(unittest.TestCase):
    def test_bad_package_rejected(self):
        with self.assertRaises(ValueError):
            caps.app_action("freeze", "com.x; rm -rf /")

    def test_protected_app_refused(self):
        with mock.patch.object(caps, "sh") as sh:
            self.assertIn("refused", caps.app_action("freeze", "com.android.systemui"))
            sh.assert_not_called()

    def test_kill_protected(self):
        with mock.patch.object(caps, "sh", side_effect=["1000\nsystem_server", ""]) as sh:
            self.assertIn("refused", caps.kill_process(1500))
            self.assertEqual(sh.call_count, 1)

    def test_denylist(self):
        with mock.patch.object(C, "load", return_value={**C.DEFAULTS, "allow_root_shell": True}), \
             mock.patch.object(caps, "sh", return_value="x"):
            self.assertIn("refused", caps.root_shell("dd if=/dev/zero of=/dev/block/sda"))
            self.assertEqual(caps.root_shell("uptime"), "x")

class Parsing(unittest.TestCase):
    def test_battery(self):
        out = "Current Battery Service state:\n  AC powered: false\n  USB powered: true\n  level: 57\n  temperature: 312\n  status: 2"
        with mock.patch.object(caps, "sh", return_value=out):
            b = caps.battery()
        self.assertEqual((b["level"], b["plugged"], b["temp_c"]), (57, True, 31.2))

    def test_ports(self):
        tcp = ("  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid\n"
               "   0: 0100007F:1F40 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10200\n"
               "   1: 00000000:15B3 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10150\n"
               "   2: 0100007F:9999 0100007F:1F40 01 00000000:00000000 00:00000000 00000000 10200")
        with mock.patch.object(caps, "sh", side_effect=[tcp, "package:com.evil uid:10150"]):
            p = caps.listening_ports()
        self.assertEqual([(x["port"], x["loopback_only"], x["owner"]) for x in p],
                         [(5555, False, "com.evil"), (8000, True, "10200")])

class SentinelRules(unittest.TestCase):
    def setUp(self):
        for f in Path(C.HOME).glob("*"):
            f.unlink()
        self.t = [1_000_000.0]
        self.s = sentinel.Sentinel(cfg=C.load(), now=lambda: self.t[0])
        p = mock.patch.multiple(caps, notify=mock.DEFAULT, set_toggle=mock.DEFAULT,
                                set_brightness=mock.DEFAULT, cpu_governor=mock.DEFAULT,
                                kill_process=mock.DEFAULT, top_processes=mock.DEFAULT,
                                drop_caches=mock.DEFAULT, trim_storage=mock.DEFAULT)
        self.m = p.start(); self.addCleanup(p.stop)
        self.m["kill_process"].return_value = "killed"
        self.m["cpu_governor"].return_value = {"current": ["powersave"]}
        self.m["drop_caches"].return_value = "dropped"

    def test_battery_hysteresis(self):
        self.s.rule_battery({"level": 18, "plugged": False})
        self.m["set_toggle"].assert_called_with("battery_saver", True)
        self.s.rule_battery({"level": 25, "plugged": False})
        self.assertEqual(self.m["set_toggle"].call_count, 1)      # no flapping
        self.s.rule_battery({"level": 25, "plugged": True})
        self.m["set_toggle"].assert_called_with("battery_saver", False)

    def test_thermal_kills_hog_not_protected_and_cooldown(self):
        self.m["top_processes"].return_value = [
            {"pid": 900, "cpu": 90, "name": "surfaceflinger"},
            {"pid": 1234, "cpu": 80, "name": "system_server"},
            {"pid": 22222, "cpu": 70, "name": "com.game.heavy"}]
        self.s.rule_thermal({"cpu_max_c": 80})
        self.m["kill_process"].assert_called_once_with(22222)
        self.m["cpu_governor"].assert_called_with("powersave")
        self.s.rule_thermal({"cpu_max_c": 80})                    # inside cooldown
        self.assertEqual(self.m["kill_process"].call_count, 1)
        self.s.rule_thermal({"cpu_max_c": 60})                    # cooled -> restore
        self.m["cpu_governor"].assert_called_with("schedutil")

    def test_new_app_alert(self):
        with mock.patch.object(caps, "list_packages", side_effect=[["a.b"], ["a.b", "c.d"]]):
            self.s.rule_apps(); self.s.rule_apps()
        msgs = [e["msg"] for e in events.recent(10)]
        self.assertTrue(any("New app installed: c.d" in m for m in msgs))
        self.assertEqual(self.m["notify"].call_count, 1)

    def test_new_port_alert(self):
        with mock.patch.object(caps, "listening_ports", side_effect=[
                [], [{"port": 5555, "owner": "com.evil", "loopback_only": False}]]):
            self.s.rule_ports(); self.s.rule_ports()
        self.assertIn("5555/com.evil", self.m["notify"].call_args[0][1])

    def test_broken_rule_does_not_stop_tick(self):
        with mock.patch.object(caps, "battery", side_effect=RuntimeError("boom")), \
             mock.patch.object(caps, "thermal", return_value={}), \
             mock.patch.object(caps, "memory", return_value={"avail_mb": 100}), \
             mock.patch.object(caps, "storage", return_value={"free_gb": 50}), \
             mock.patch.object(caps, "list_packages", return_value=[]), \
             mock.patch.object(caps, "listening_ports", return_value=[]), \
             mock.patch.object(self.s, "rule_backup"):
            self.s.tick()
        self.m["drop_caches"].assert_called_once()               # memory rule still ran
        self.assertIn("heartbeat", events.load_state())
        self.assertTrue(any(e["kind"] == "error" for e in events.recent(10)))

if __name__ == "__main__":
    unittest.main(verbosity=2)
