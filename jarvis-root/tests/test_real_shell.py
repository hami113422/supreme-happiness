"""Runs the trickier root commands in a real shell, against temp files and a throwaway process."""
import copy, os, subprocess, tarfile, tempfile, unittest
from pathlib import Path
from unittest import mock

os.environ.setdefault("JARVIS_ROOT_HOME", tempfile.mkdtemp())
from jarvis_root import caps, config as C, root


class RealShell(unittest.TestCase):
    def setUp(self):
        p = mock.patch.multiple(root, SHELL="/bin/sh", SYSTEM_PATH="/usr/local/bin:/usr/bin:/bin")
        p.start(); self.addCleanup(p.stop)
        self.d = Path(tempfile.mkdtemp())

    def backup(self, **over):
        c = copy.deepcopy(C.DEFAULTS)
        c["backup"].update(dest=str(self.d / "out dir"), paths=[str(self.d / "oj")], **over)
        with mock.patch.object(C, "load", return_value=c):
            return caps.backup_now()

    def test_backup_is_readable_private_and_skips_bulk(self):
        (self.d / "oj/models").mkdir(parents=True)
        (self.d / "oj/models/big.gguf").write_text("x")
        (self.d / "oj/config.toml").write_text("k")
        out = self.backup()
        with tarfile.open(out) as t:
            names = t.getnames()
        self.assertTrue(any(n.endswith("oj/config.toml") for n in names))
        self.assertFalse(any("big.gguf" in n for n in names))
        self.assertEqual(os.stat(out).st_mode & 0o077, 0)

    def test_old_backups_are_rotated_only_after_a_good_one(self):
        (self.d / "out dir").mkdir()
        for i in range(4):
            f = self.d / f"out dir/jarvis-old{i}.tar.gz"
            f.write_text(""); os.utime(f, (i + 1, i + 1))
        with self.assertRaises(root.RootError):   # nothing to back up
            self.backup(keep=2)
        self.assertEqual(len(list((self.d / "out dir").iterdir())), 4)
        (self.d / "oj").mkdir()
        self.backup(keep=2)
        left = sorted(p.name for p in (self.d / "out dir").iterdir())
        self.assertEqual(len(left), 2)
        self.assertIn("jarvis-old3.tar.gz", left)

    def test_process_lookup_reads_owner_and_full_command(self):
        p = subprocess.Popen(["sleep", "30"])
        self.addCleanup(p.wait); self.addCleanup(p.kill)
        with mock.patch.object(caps, "FIRST_APP_UID", 0), mock.patch.object(caps, "termux_uid", return_value=-1):
            self.assertEqual(caps.kill_process(p.pid), f"killed {p.pid} (sleep 30)")
        self.assertEqual(p.wait(5), -9)

    def test_notification_text_never_reaches_a_shell(self):
        with mock.patch.object(root, "run", return_value=(0, "", "")) as run:
            caps.notify("'; reboot; '", "$(reboot)")
        argv = run.call_args.args[0]
        self.assertIsInstance(argv, list)
        self.assertIn("$(reboot)", argv)

    def test_failing_command_list_is_an_error(self):
        with self.assertRaises(root.RootError):
            root.sh(["false"], check=True)

    @unittest.skipUnless(os.getuid() == 0, "needs root")
    def test_steps_down_to_another_user(self):
        self.assertEqual(root.sh("id -u; id -g; id -G", user=2000).split(), ["2000"] * 3)


if __name__ == "__main__":
    unittest.main()
