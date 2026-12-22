"""Finding where OpenJarvis lives: plain Termux, or a Linux environment inside it."""
import tempfile, unittest
from pathlib import Path

from jarvis_root import detect as D


class Detect(unittest.TestCase):
    def setUp(self):
        t = Path(tempfile.mkdtemp())
        self.home, self.prefix = t / "home", t / "usr"
        self.home.mkdir(); self.prefix.mkdir()

    def make(self, base, config=True, binary=True):
        if config:
            (base / ".openjarvis").mkdir(parents=True)
            (base / ".openjarvis/config.toml").write_text("")
        if binary:
            b = base / ".local/bin/jarvis"
            b.parent.mkdir(parents=True)
            b.write_text("")

    def distro(self, name, old=False):
        p = self.prefix / "var/lib/proot-distro"
        r = p / "installed-rootfs" / name if old else p / "containers" / name / "rootfs"
        (r / "root").mkdir(parents=True)
        return r

    def pick(self, **k):
        return D.choose(D.find(self.home, self.prefix, env={}), **k)

    def test_plain_termux(self):
        self.make(self.home)
        i = self.pick()
        self.assertEqual((i.kind, i.config_dir), ("termux", self.home / ".openjarvis"))
        self.assertEqual(i.start_cmd(8000),
                         f"{self.home}/.local/bin/jarvis serve --host 127.0.0.1 --port 8000")

    def test_proot_distro_current_layout(self):
        r = self.distro("ubuntu"); self.make(r / "root")
        i = self.pick()
        self.assertEqual((i.kind, i.distro, i.user, i.rootfs), ("proot", "ubuntu", "root", r))
        self.assertEqual(i.start_cmd(8000), "proot-distro login ubuntu --user root -- "
                         "/root/.local/bin/jarvis serve --host 127.0.0.1 --port 8000")

    def test_proot_distro_old_layout_and_normal_user(self):
        r = self.distro("debian", old=True); self.make(r / "home/tony")
        i = self.pick()
        self.assertEqual((i.distro, i.user), ("debian", "tony"))

    def test_leftover_empty_config_does_not_hide_the_real_install(self):
        self.make(self.home, binary=False)
        self.make(self.distro("ubuntu") / "root")
        self.assertEqual(self.pick().kind, "proot")

    def test_nothing_found(self):
        with self.assertRaisesRegex(D.NotFound, "--openjarvis-dir"):
            self.pick()

    def test_two_installs_need_a_choice(self):
        self.make(self.home); self.make(self.distro("ubuntu") / "root")
        with self.assertRaisesRegex(D.NotFound, "--distro ubuntu"):
            self.pick()
        self.assertEqual(self.pick(distro="ubuntu").kind, "proot")
        self.assertEqual(self.pick(distro="termux").kind, "termux")

    def test_openjarvis_home_override(self):
        d = self.home / "elsewhere"; d.mkdir()
        i = D.choose(D.find(self.home, self.prefix, env={"OPENJARVIS_HOME": str(d)}))
        self.assertEqual(i.config_dir, d)

    def test_explicit_directory(self):
        d = self.home / "x"; d.mkdir()
        i = self.pick(openjarvis_dir=d)
        self.assertEqual((i.kind, i.config_dir, i.start_cmd(1)), ("custom", d, None))


if __name__ == "__main__":
    unittest.main()
