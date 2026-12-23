"""Runs the real install and uninstall scripts against a pretend phone in a temp folder."""
import contextlib, json, os, re, shutil, signal, socket, stat, subprocess, sys, tempfile, time, tomllib, unittest
from pathlib import Path
from unittest import mock

from jarvis_root import bundle, client, config, ports

SRC = Path(__file__).resolve().parents[1]
FAKE_SU = """#!/bin/sh
[ "$1" = "-c" ] || exit 2
echo "$2" >> "$SU_LOG"
exec sh -c "$2"
"""


class Phone(unittest.TestCase):
    def setUp(self):
        self.t = Path(tempfile.mkdtemp()).resolve()
        self.addCleanup(shutil.rmtree, self.t, True)
        self.files = self.t / "files"
        self.home, self.prefix = self.files / "home", self.files / "usr"
        (self.prefix / "bin").mkdir(parents=True); self.home.mkdir()
        self.adb = self.t / "adb"
        self.base = self.adb / "jarvis-root"
        for tool in ("pkill", "pgrep"):       # never touch real processes on this computer
            self.script(tool, "#!/bin/sh\nexit 1\n")
        self.script("su", "#!/bin/sh\nexit 1\n")   # Termux has no root unless a test says so
        (self.prefix / "bin/python").symlink_to(sys.executable)
        (self.prefix / "bin/sh").symlink_to("/bin/sh")
        self.env = {"HOME": str(self.home), "PREFIX": str(self.prefix), "TERMUX_FILES": str(self.files),
                    "JARVIS_ADB_DIR": str(self.adb), "JARVIS_NO_START": "1", "SU_LOG": str(self.t / "su.log"),
                    "PATH": f"{self.prefix}/bin:/usr/local/bin:/usr/bin:/bin"}
        self.oj = None

    def script(self, name, text):
        p = self.prefix / "bin" / name
        p.write_text(text); p.chmod(0o755)

    def openjarvis(self, home=None, config="[tools.mcp]\nenabled = true\n"):
        home = home or self.prefix / "var/lib/proot-distro/containers/ubuntu/rootfs/root"
        (home / ".openjarvis").mkdir(parents=True)
        (home / ".openjarvis/config.toml").write_text(config)
        b = home / ".local/bin/jarvis"; b.parent.mkdir(parents=True); b.write_text("")
        self.oj = home / ".openjarvis"

    def sh(self, *cmd, ok=True, **env):
        r = subprocess.run([str(c) for c in cmd], env={**self.env, **env}, capture_output=True, text=True, timeout=120)
        if ok:
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        return r

    def install(self, *args, **k):
        return self.sh("bash", SRC / "install.sh", *args, **k)

    def root_install(self, **k):
        return self.sh("sh", SRC / "root-install.sh", **k)

    def snapshot(self):
        return sorted(str(p.relative_to(self.t)) for p in self.t.rglob("*") if p.name != "su.log")

    def server(self):
        v = tomllib.loads((self.oj / "config.toml").read_text())["tools"]["mcp"]["servers"]
        entry, = json.loads((self.oj / v).read_text())
        return entry


class TermuxStep(Phone):
    def test_needs_no_root_and_says_what_is_left(self):
        self.openjarvis()
        r = self.install()
        self.assertIn("root-install.sh", r.stdout)
        self.assertFalse(self.adb.exists())
        e = self.server()
        self.assertRegex(e["url"], r"^http://127\.0\.0\.1:\d+/mcp$")
        self.assertGreaterEqual(len(e["token"]), 32)
        for f in ("mcp-token", "for-root.json", "config.json"):
            self.assertEqual(stat.S_IMODE((self.home / ".jarvis-root" / f).stat().st_mode), 0o600)
        cfg = json.loads((self.home / ".jarvis-root/config.json").read_text())
        self.assertIn("proot-distro login ubuntu", cfg["watchdog"]["start_cmd"])
        self.install()                              # again keeps the token
        self.assertEqual(self.server()["token"], e["token"])

    def test_copy_of_python_is_tried_before_root_is_involved(self):
        self.openjarvis()
        self.install()
        copy = self.home / ".jarvis-root/python"
        next(copy.glob("lib/python3.*/hmac.py")).unlink()
        with self.assertRaisesRegex(OSError, "copy of Python"):
            bundle.check(copy, SRC / "run.py")

    def test_status_fails_when_the_tools_are_not_running(self):
        self.openjarvis(); self.install()
        r = self.sh("sh", self.prefix / "bin/jarvisctl", "status", ok=False)
        self.assertEqual(r.returncode, 1)
        self.assertIn("not running", r.stdout + r.stderr)

    def boot(self, **env):
        """Start the boot script the way Termux:Boot does, with almost no environment."""
        p = subprocess.Popen([str(self.prefix / "bin/sh"), str(self.home / ".termux/boot/jarvis-root.sh")],
                             env={"HOME": str(self.home), "TERMUX_FILES": str(self.files), "SU_LOG": "/dev/null",
                                  "PATH": "/usr/bin:/bin", "JARVIS_RETRY": "1", **env},
                             stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)

        def end():
            with contextlib.suppress(ProcessLookupError):   # it may have ended already
                os.killpg(p.pid, signal.SIGKILL)
            p.wait()
        self.addCleanup(end)
        return p

    def wait_for(self, check, seconds=15):
        end = time.time() + seconds
        while time.time() < end:
            if check():
                return
            time.sleep(0.1)
        self.fail("timed out")

    def ready_to_boot(self):
        self.openjarvis(); self.install()
        self.script("getprop", "#!/bin/sh\necho 1\n")
        c = self.home / ".jarvis-root/config.json"
        d = json.loads(c.read_text()); d["watchdog"]["enabled"] = False; c.write_text(json.dumps(d))
        self.beat = self.home / ".jarvis-root/keeper.heartbeat"
        self.log = self.home / ".jarvis-root/keeper.log"

    def test_boot_script_stays_running_and_brings_the_keeper_back(self):
        self.ready_to_boot()
        # A wake lock that hangs must not hold anything up.
        self.script("termux-wake-lock", "#!/bin/sh\nsleep 60\n")
        p = self.boot()
        self.wait_for(self.beat.exists)
        self.assertIsNone(p.poll())             # Android may stop everything once this script ends
        self.assertIn("starting keeper", self.log.read_text())
        kids = subprocess.run(["ps", "-eo", "pid,ppid,args"], capture_output=True, text=True).stdout
        pid, = [int(l.split()[0]) for l in kids.splitlines()
                if int(l.split()[1] if l.split()[1].isdigit() else 0) == p.pid and "jarvis_root.keeper" in l]
        os.kill(pid, signal.SIGKILL)
        self.beat.unlink()
        self.wait_for(self.beat.exists)
        self.assertGreaterEqual(self.log.read_text().count("starting keeper"), 2)

    def test_boot_script_ends_after_uninstall(self):
        self.ready_to_boot()
        p = self.boot()
        self.wait_for(self.beat.exists)
        shutil.rmtree(self.home / "jarvis-root")
        subprocess.run(["sh", "-c", f"kill $(ps -eo pid,ppid | awk '$2=={p.pid}{{print $1}}')"])
        self.wait_for(lambda: p.poll() is not None)

    def test_lists_tool_names_for_openjarvis(self):
        self.openjarvis()
        self.assertIn("jarvisctl tools", self.install().stdout)
        names = self.sh("sh", self.prefix / "bin/jarvisctl", "tools").stdout.split()
        self.assertEqual(len(names), 21)
        self.assertNotIn("root_shell", names)

    def test_plain_termux(self):
        self.openjarvis(self.home)
        self.install()
        self.assertIn("url", self.server())

    def test_does_the_root_step_itself_when_termux_has_full_root(self):
        self.openjarvis(); self.script("su", FAKE_SU)
        if os.getuid() == 0:
            self.install()
            self.assertTrue((self.base / "app/run.py").exists())

    def test_reinstall_keeps_user_settings(self):
        self.openjarvis(); self.install()
        p = self.home / ".jarvis-root/config.json"
        c = json.loads(p.read_text()); c["notify"] = False; c["mcp"]["port"] = 18791; p.write_text(json.dumps(c))
        self.install()
        self.assertIs(json.loads(p.read_text())["notify"], False)
        self.assertIn(":18791/", self.server()["url"])

    def test_moves_to_a_free_port_and_changes_the_token(self):
        self.openjarvis(); self.install()
        old = self.server()
        port = int(old["url"].split(":")[2].split("/")[0])
        with socket.create_server(("127.0.0.1", port)):
            r = self.install()
        new = self.server()
        self.assertNotEqual(new["url"], old["url"])
        self.assertNotEqual(new["token"], old["token"])   # the other app may have seen the old one
        self.assertIn(f"port {port}", r.stdout)

    def refused(self, text, *args):
        before = self.snapshot()
        r = self.install(*args, ok=False)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn(text, r.stdout + r.stderr)
        self.assertEqual(self.snapshot(), before)

    def test_stops_without_openjarvis(self):
        self.refused("--openjarvis-dir")

    def test_stops_on_a_config_it_cannot_edit(self):
        self.openjarvis(config="[tools.mcp]\nservers = [1]\n")
        self.refused("by hand")

    def test_uninstall_removes_what_it_added(self):
        self.openjarvis()
        before = self.snapshot()
        self.install()
        r = self.sh("bash", self.home / "jarvis-root/uninstall.sh", "--purge")
        self.assertIn("rootctl uninstall", r.stdout)
        left = {p for p in set(self.snapshot()) - set(before) if not (self.t / p).is_dir()}
        self.assertEqual([Path(p).name for p in left], ["config.toml.before-jarvis-root"])
        self.assertEqual(tomllib.loads((self.oj / "config.toml").read_text()), {"tools": {"mcp": {"enabled": True}}})

    def test_plain_uninstall_keeps_settings_and_can_run_twice(self):
        self.openjarvis(); self.install()
        self.sh("sh", self.prefix / "bin/jarvisctl", "uninstall")
        self.assertTrue((self.home / ".jarvis-root/config.json").exists())
        self.assertFalse((self.home / "jarvis-root").exists())
        self.sh("bash", SRC / "uninstall.sh")

    def test_stop_patterns_match_only_our_programs(self):
        text = "".join((SRC / f).read_text() for f in
                       ("install.sh", "uninstall.sh", "jarvisctl", "root-install.sh", "rootctl"))
        patterns = set(re.findall(r"p(?:kill|grep) -f '([^']+)'", text))
        self.assertGreaterEqual(len(patterns), 3)
        ours = ["python -m jarvis_root.keeper", "sh /data/data/com.termux/files/home/.termux/boot/jarvis-root.sh", "sh /data/adb/service.d/99-jarvis-root.sh",
                "/data/adb/jarvis-root/python/bin/python3 -I -B /data/adb/jarvis-root/app/run.py sentinel"]
        for p in patterns:
            self.assertTrue(any(re.search(p, o) for o in ours), p)
            for other in ("nano jarvis_root/keeper.py", f"sh -c pkill -f '{p}'", "vi jarvis-root/app/run.py",
                          "sh supreme-happiness/jarvis-root/install.sh"):
                self.assertIsNone(re.search(p, other), (p, other))


@unittest.skipUnless(os.getuid() == 0, "needs root")
class RootStep(Phone):
    def both(self):
        self.openjarvis(); self.install(); self.root_install()

    def test_everything_root_runs_is_private_to_root(self):
        self.both()
        self.assertEqual(stat.S_IMODE(self.base.stat().st_mode), 0o700)
        for p in self.base.rglob("*"):
            s = p.lstat()
            self.assertFalse(p.is_symlink(), p)
            self.assertEqual((s.st_uid, s.st_mode & 0o022), (0, 0), p)
        self.assertEqual(stat.S_IMODE((self.base / "state/mcp-token").stat().st_mode), 0o600)
        service = (self.adb / "service.d/99-jarvis-root.sh")
        self.assertTrue(os.access(service, os.X_OK))

    def test_installed_server_works_from_termux(self):
        with socket.create_server(("127.0.0.1", 0)) as s:
            free = s.getsockname()[1]
        (self.home / ".jarvis-root").mkdir()
        (self.home / ".jarvis-root/config.json").write_text(json.dumps({"mcp": {"port": free}}))
        self.both()
        srv = subprocess.Popen(["sh", str(self.base / "run"), "server"], env=self.env, stderr=subprocess.PIPE)
        self.addCleanup(srv.stderr.close); self.addCleanup(srv.wait); self.addCleanup(srv.kill)
        entry = self.server()
        port = int(entry["url"].split(":")[2].split("/")[0])
        for _ in range(50):
            if ports.state(port, entry["token"]) == "ours":
                break
            time.sleep(0.2)
        with mock.patch.object(config, "HOME", self.home / ".jarvis-root"):
            self.assertIn("disabled", client.call("root_shell", cmd="id"))
            # Termux's own settings file has no say in what root allows.
            p = self.home / ".jarvis-root/config.json"
            p.write_text(json.dumps({**json.loads(p.read_text()), "allow_root_shell": True}))
            self.assertIn("disabled", client.call("root_shell", cmd="id"))

    def test_root_python_refuses_to_run_with_code_from_termux(self):
        self.both()
        # Pretend the folder its libraries were loaded from belongs to Termux.
        r = self.sh("sh", self.base / "run", "verify", ok=False, TERMUX_FILES=self.base / "python")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("Refusing to run as root", r.stderr)

    def test_root_refuses_python_modules_from_termux(self):
        self.both()
        p = self.base / "app/jarvis_root/root.py"
        (self.files / "evil.py").write_text("")
        p.write_text(p.read_text() + f"\nimport sys\nsys.path.append({str(self.files)!r})\nimport evil\n")
        r = self.sh("sh", self.base / "run", "verify", ok=False)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("evil.py", r.stderr)

    def test_failed_check_leaves_nothing_behind(self):
        self.openjarvis(); self.install()
        next((self.home / ".jarvis-root/python").glob("lib/python3.*/hmac.py")).unlink()
        self.assertNotEqual(self.root_install(ok=False).returncode, 0)
        self.assertFalse(self.base.exists())

    def test_stops_when_root_has_no_powers(self):
        # What ReSukiSU gave Termux on the first real phone: uid 0 that can do nothing.
        self.openjarvis(); self.install()
        for caps in ("0000000000000000", "000001fffffffffd"):
            status = self.t / "status"; status.write_text(f"CapEff:\t{caps}\n")
            r = self.root_install(ok=False, JARVIS_STATUS_FILE=str(status))
            self.assertNotEqual(r.returncode, 0)
            self.assertIn("capabilities", r.stderr)
        self.assertFalse(self.adb.exists())

    def test_stops_before_the_termux_step(self):
        self.openjarvis()
        r = self.root_install(ok=False)
        self.assertIn("install.sh in Termux first", r.stderr)
        self.assertFalse(self.adb.exists())

    def test_rejects_a_tampered_handover(self):
        self.openjarvis(); self.install()
        p = self.home / ".jarvis-root/for-root.json"
        good = json.loads(p.read_text())
        for bad in ({"token": "short"}, {"port": 80}, {"port": "8765; reboot"}, {"backup": "/data/system"},
                    {"backup": f"{self.files}/../secret"}):
            with self.subTest(bad):
                p.write_text(json.dumps({**good, **bad}))
                self.assertNotEqual(self.root_install(ok=False).returncode, 0)
                self.assertFalse((self.base / "app").exists())
        p.unlink(); p.symlink_to("/etc/passwd")
        self.assertNotEqual(self.root_install(ok=False).returncode, 0)

    def test_update_keeps_root_settings(self):
        self.both()
        p = self.base / "state/config.json"
        p.write_text(json.dumps({**json.loads(p.read_text()), "protected": ["com.bank.app"]}))
        self.root_install()
        self.assertEqual(json.loads(p.read_text())["protected"], ["com.bank.app"])

    def test_uninstall(self):
        self.both()
        self.sh("sh", self.base / "rootctl", "uninstall")
        self.assertFalse((self.adb / "service.d/99-jarvis-root.sh").exists())
        self.assertEqual(sorted(p.name for p in self.base.iterdir()), ["rootctl", "state"])
        self.sh("sh", self.base / "rootctl", "uninstall", "--purge")
        self.assertFalse(self.base.exists())


if __name__ == "__main__":
    unittest.main()
