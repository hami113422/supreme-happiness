"""Runs the real install.sh and uninstall.sh against a pretend phone in a temp folder."""
import json, os, re, shutil, socket, subprocess, sys, tempfile, tomllib, unittest
from pathlib import Path

SRC = Path(__file__).resolve().parents[1]

FAKE_SU = """#!/bin/sh
[ -n "$NO_ROOT" ] && { echo "Permission denied" >&2; exit 1; }
[ "$1" = "-c" ] || exit 2
echo "$2" >> "$SU_LOG"
case "$2" in *CapEff*) printf '0\nCapEff:\t%s\n' "${CAPS:-000001ffffffffff}";; *pkill*|*pgrep*) exit 1;; *) exec sh -c "$2";; esac
"""


class Install(unittest.TestCase):
    def setUp(self):
        self.t = Path(tempfile.mkdtemp()).resolve()
        self.addCleanup(shutil.rmtree, self.t, True)
        self.files = self.t / "files"
        self.home, self.prefix = self.files / "home", self.files / "usr"
        (self.prefix / "bin").mkdir(parents=True); self.home.mkdir()
        self.service = self.t / "adb/service.d"
        self.script("su", FAKE_SU)
        for tool in ("pkill", "pgrep"):       # never touch real processes on this computer
            self.script(tool, "#!/bin/sh\nexit 1\n")
        self.script("pkg", "#!/bin/sh\nexit 0\n")
        (self.prefix / "bin/python").symlink_to(sys.executable)
        (self.prefix / "bin/sh").symlink_to("/bin/sh")
        self.env = {"HOME": str(self.home), "PREFIX": str(self.prefix), "TERMUX_FILES": str(self.files),
                    "JARVIS_ADB_DIR": str(self.t / "adb"), "JARVIS_NO_START": "1", "SU_LOG": str(self.t / "su.log"),
                    "PATH": f"{self.prefix}/bin:/usr/local/bin:/usr/bin:/bin"}

    def script(self, name, text):
        p = self.prefix / "bin" / name
        p.write_text(text); p.chmod(0o755)

    def openjarvis(self, home, config="[tools.mcp]\nenabled = true\n"):
        (home / ".openjarvis").mkdir(parents=True)
        (home / ".openjarvis/config.toml").write_text(config)
        b = home / ".local/bin/jarvis"; b.parent.mkdir(parents=True); b.write_text("")
        return home / ".openjarvis"

    def run_sh(self, name, *args, ok=True, **env):
        r = subprocess.run(["bash", str(SRC / name), *args], env={**self.env, **env},
                           capture_output=True, text=True, timeout=60)
        if ok:
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        return r

    def snapshot(self):
        return sorted(str(p.relative_to(self.t)) for p in self.t.rglob("*") if p.name != "su.log")

    def servers(self, oj):
        v = tomllib.loads((oj / "config.toml").read_text())["tools"]["mcp"]["servers"]
        return json.loads((oj / v).read_text())

    def test_termux_install_gives_a_working_stdio_server(self):
        oj = self.openjarvis(self.home)
        self.run_sh("install.sh")
        entry, = self.servers(oj)
        msg = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/list"}) + "\n"
        r = subprocess.run([entry["command"], *entry["args"]], input=msg, env=self.env,
                           capture_output=True, text=True, timeout=20)
        self.assertEqual(len(json.loads(r.stdout)["result"]["tools"]), 22, r.stderr)
        self.assertTrue(os.access(self.service / "99-jarvis-root.sh", os.X_OK))
        self.assertTrue(os.access(self.home / ".termux/boot/jarvis-root.sh", os.X_OK))

    def test_distro_install_uses_http_with_a_private_token(self):
        rootfs = self.prefix / "var/lib/proot-distro/containers/ubuntu/rootfs"
        oj = self.openjarvis(rootfs / "root")
        self.run_sh("install.sh")
        entry, = self.servers(oj)
        self.assertRegex(entry["url"], r"^http://127\.0\.0\.1:\d+/mcp$")
        self.assertGreaterEqual(len(entry["token"]), 32)
        self.assertEqual((self.home / ".jarvis-root/mcp-token").stat().st_mode & 0o777, 0o600)
        cfg = json.loads((self.home / ".jarvis-root/config.json").read_text())
        self.assertIn("proot-distro login ubuntu", cfg["watchdog"]["start_cmd"])
        self.assertEqual(cfg["backup"]["paths"][0], str(oj))
        self.assertNotIn("allow_root_shell", cfg)
        before = entry["token"]
        self.run_sh("install.sh")                       # reinstall keeps the token
        self.assertEqual(self.servers(oj)[0]["token"], before)

    def test_reinstall_keeps_user_settings(self):
        self.openjarvis(self.home)
        self.run_sh("install.sh")
        p = self.home / ".jarvis-root/config.json"
        c = json.loads(p.read_text()); c["battery"] = {"saver_on_below": 33}; p.write_text(json.dumps(c))
        self.run_sh("install.sh")
        self.assertEqual(json.loads(p.read_text())["battery"], {"saver_on_below": 33})

    def assert_changes_nothing(self, text, *args, **env):
        before = self.snapshot()
        r = self.run_sh("install.sh", *args, ok=False, **env)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn(text, r.stdout + r.stderr)
        self.assertEqual(self.snapshot(), before)

    def test_stops_without_openjarvis(self):
        self.assert_changes_nothing("--openjarvis-dir")

    def test_stops_without_root(self):
        self.openjarvis(self.home)
        self.assert_changes_nothing("Magisk", NO_ROOT="1")

    def test_stop_patterns_match_only_our_programs(self):
        text = "".join((SRC / f).read_text() for f in ("install.sh", "uninstall.sh", "jarvisctl"))
        patterns = set(re.findall(r"p(?:kill|grep) -f '([^']+)'", text))
        self.assertGreaterEqual(len(patterns), 4)
        ours = ["python -m jarvis_root.sentinel", "python -m jarvis_root.keeper", "sh /x/99-jarvis-root.sh",
                "python -m jarvis_root.mcp_server --http"]
        for p in patterns:
            self.assertTrue(any(re.search(p, o) for o in ours), p)
            for other in ("nano jarvis_root/keeper.py", f"sh -c pkill -f '{p}'", "vi jarvis_root/sentinel.py"):
                self.assertIsNone(re.search(p, other), (p, other))

    def test_stops_when_root_has_no_powers(self):
        # What ReSukiSU gave Termux on the first real phone: uid 0 that can do nothing.
        self.openjarvis(self.home)
        self.assert_changes_nothing("capabilities", CAPS="0000000000000000")

    def test_stops_when_root_cannot_override_file_permissions(self):
        self.openjarvis(self.home)
        self.assert_changes_nothing("capabilities", CAPS="000001fffffffffd")

    def test_moves_to_a_free_port_and_changes_the_token(self):
        oj = self.openjarvis(self.prefix / "var/lib/proot-distro/containers/ubuntu/rootfs/root")
        self.run_sh("install.sh")
        old, = self.servers(oj)
        port = int(old["url"].split(":")[2].split("/")[0])
        with socket.create_server(("127.0.0.1", port)):
            r = self.run_sh("install.sh")
        new, = self.servers(oj)
        self.assertNotEqual(new["url"], old["url"])
        self.assertNotEqual(new["token"], old["token"])   # the other app may have seen the old one
        self.assertIn(f"port {port}", r.stdout)
        cfg = json.loads((self.home / ".jarvis-root/config.json").read_text())
        self.assertIn(f":{cfg['mcp']['port']}/", new["url"])

    def test_stops_on_a_config_it_cannot_edit(self):
        self.openjarvis(self.home, "[tools.mcp]\nservers = [1]\n")
        self.assert_changes_nothing("by hand")

    def test_uninstall_removes_everything_it_added(self):
        self.openjarvis(self.home)
        before = self.snapshot()
        self.run_sh("install.sh")
        self.run_sh("uninstall.sh", "--purge")
        left = set(self.snapshot()) - set(before)
        self.assertEqual({p for p in left if not (self.t / p).is_dir()},
                         {"files/home/.openjarvis/config.toml.before-jarvis-root"})
        self.assertEqual(tomllib.loads((self.home / ".openjarvis/config.toml").read_text()),
                         {"tools": {"mcp": {"enabled": True}}})

    def test_plain_uninstall_keeps_settings_and_can_run_twice(self):
        self.openjarvis(self.home)
        self.run_sh("install.sh")
        self.run_sh("uninstall.sh")
        self.assertTrue((self.home / ".jarvis-root/config.json").exists())
        self.assertFalse((self.home / "jarvis-root").exists())
        self.run_sh("uninstall.sh")

    def test_uninstall_from_the_installed_copy(self):
        self.openjarvis(self.home)
        self.run_sh("install.sh")
        r = subprocess.run(["sh", str(self.prefix / "bin/jarvisctl"), "uninstall"], env=self.env,
                           capture_output=True, text=True, timeout=60)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertFalse((self.home / "jarvis-root").exists())
        self.assertFalse((self.prefix / "bin/jarvisctl").exists())

    def test_uninstall_without_root_says_what_is_left(self):
        self.openjarvis(self.home)
        self.run_sh("install.sh")
        r = self.run_sh("uninstall.sh", ok=False, NO_ROOT="1")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("99-jarvis-root.sh", r.stdout + r.stderr)


if __name__ == "__main__":
    unittest.main()
