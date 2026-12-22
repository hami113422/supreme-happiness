"""Runs the trickier root commands in a real shell, against temp files and a throwaway process."""
import copy, os, subprocess, tarfile, tempfile, unittest
from pathlib import Path
from unittest import mock

os.environ.setdefault("JARVIS_ROOT_HOME", tempfile.mkdtemp())
from jarvis_root import caps, config as C, root


class RealShell(unittest.TestCase):
    def setUp(self):
        p = mock.patch.object(root, "_argv", side_effect=lambda cmd: ["sh", "-c", cmd])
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

    def test_quotes_in_a_notification_are_text_not_commands(self):
        mark = self.d / "pwned"
        with self.assertRaises(root.RootError):   # there is no Android `cmd` here
            caps.notify(f"'; touch {mark}; '", f"$(touch {mark})`touch {mark}`")
        self.assertFalse(mark.exists())


if __name__ == "__main__":
    unittest.main()
