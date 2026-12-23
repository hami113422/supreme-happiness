"""Collecting a self-contained Python, using small compiled programs with nested libraries."""
import shutil, subprocess, sys, sysconfig, tempfile, unittest
from pathlib import Path
from unittest import mock

from jarvis_root import bundle


@unittest.skipUnless(shutil.which("gcc") and sys.maxsize > 2**32, "needs gcc")
class Bundle(unittest.TestCase):
    def setUp(self):
        self.t = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.t)
        lib = self.t / "usr/lib"; self.path = f"-Wl,-rpath,{lib}"; std = lib / "python9.9/lib-dynload"; std.mkdir(parents=True)
        (self.t / "usr/bin").mkdir()
        self.cc("int deep(){return 7;}", "-shared", "-Wl,-soname,libdeep.so.1", out=lib / "libdeep.so.1.2")
        (lib / "libdeep.so.1").symlink_to("libdeep.so.1.2")
        self.cc("int deep();int mid(){return deep();}", "-shared", "-Wl,-soname,libmid.so", lib / "libdeep.so.1", out=lib / "libmid.so")
        self.cc("int mid();int main(){return mid();}", lib / "libmid.so", f"-Wl,-rpath-link,{lib}", self.path, "-Wl,--enable-new-dtags",
                out=self.t / "usr/bin/python9.9")
        self.cc("int deep();int m(){return deep();}", "-shared", lib / "libdeep.so.1", self.path, "-Wl,--disable-new-dtags",
                out=std / "_mod.so")
        for name in ("_ssl.cpython-99.so", "_hashlib.cpython-99.so"):
            self.cc("int x(){return 1;}", "-shared", out=std / name)
        self.cc("int x(){return 1;}", "-shared", out=lib / "libunused.so")
        (std.parent / "os.py").write_text(""); (std.parent / "site-packages").mkdir()
        (std.parent / "site-packages/evil.py").write_text("")

    def cc(self, code, *args, out):
        subprocess.run(["gcc", "-fPIC", "-x", "c", "-", "-x", "none", *map(str, args), "-o", str(out)],
                       input=code, text=True, check=True)

    def search_paths(self, folder):
        found = {}
        for p in folder.rglob("*"):
            if p.is_file() and p.read_bytes()[:4] == b"\x7fELF":
                out = subprocess.run(["readelf", "-dW", p], capture_output=True, text=True, check=True).stdout
                for kind in ("(RUNPATH)", "(RPATH)"):
                    if kind in out:
                        found[p.name] = kind.strip("()")
        return found

    def test_copy_runs_without_the_original(self):
        usr = self.t / "usr"
        with mock.patch.object(sys, "executable", str(usr / "bin/python9.9")), \
             mock.patch.object(sys, "base_prefix", str(usr)), \
             mock.patch.object(sysconfig, "get_path", return_value=str(usr / "lib/python9.9")):
            bundle.build(self.t / "copy")
        self.assertEqual(self.search_paths(usr), {"python9.9": "RUNPATH", "_mod.so": "RPATH"})
        self.assertEqual(self.search_paths(self.t / "copy"), {})
        # OpenSSL opens more libraries, and a settings file, from Termux while it runs.
        self.assertEqual([p.name for p in (self.t / "copy/lib/python9.9/lib-dynload").iterdir()], ["_mod.so"])
        shutil.rmtree(usr)
        lib = self.t / "copy/lib"
        self.assertEqual(sorted(p.name for p in lib.iterdir()), ["libdeep.so.1", "libmid.so", "python9.9"])
        self.assertFalse(any(p.is_symlink() for p in lib.rglob("*")))
        self.assertFalse((lib / "python9.9/site-packages").exists())
        r = subprocess.run([self.t / "copy/bin/python3"], env={"LD_LIBRARY_PATH": str(lib)})
        self.assertEqual(r.returncode, 7)


if __name__ == "__main__":
    unittest.main()
