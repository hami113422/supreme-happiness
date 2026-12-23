"""Make a self-contained copy of Python for the root side.

If root ran Termux's own Python, any program in Termux could edit that Python and
become root. So root gets a copy, which root-install.sh moves to a folder that only
root can write to. This file runs in Termux and collects the copy: the program, the
standard library, and every shared library those need.
"""
import shutil
import struct
import subprocess
import sys
import sysconfig
from pathlib import Path

from . import config as C

SKIP_DIRS = {"site-packages", "dist-packages", "__pycache__", "test", "tests", "idlelib", "tkinter", "turtledemo",
             "ensurepip", "lib2to3", "pydoc_data"}
# OpenSSL (_ssl and _hashlib) is left out on purpose. While running, it opens libraries by
# name and reads a settings file in Termux that can name more code to load. Nothing here
# needs it: Python has its own SHA-256.
SKIP_MODULES = ("_ssl", "_hashlib", "_tkinter", "_sqlite3", "_curses", "readline", "_dbm", "_gdbm", "_test", "_xx", "xx", "_ctypes_test")


RPATH, RUNPATH = 15, 29


def _dynamic(data):
    """An ELF file's list of (tag, value) entries, where it starts, and its loaded parts."""
    if data[:4] != b"\x7fELF":
        return [], 0, []
    if data[4:6] != b"\x02\x01":
        raise OSError("only 64-bit phones are supported")
    phoff, = struct.unpack_from("<Q", data, 32)
    size, count = struct.unpack_from("<HH", data, 54)
    loads, start, length = [], 0, 0
    for i in range(count):
        kind, _, offset, vaddr, _, filesz = struct.unpack_from("<IIQQQQ", data, phoff + i * size)
        if kind == 1:
            loads.append((vaddr, offset, filesz))
        elif kind == 2:
            start, length = offset, filesz
    entries = [struct.unpack_from("<QQ", data, at) for at in range(start, start + length, 16)]
    end = next((i for i, (tag, _) in enumerate(entries) if tag == 0), len(entries))
    return entries[:end], start, loads


def needed(path):
    """Names of the shared libraries an ELF file asks for."""
    data = Path(path).read_bytes()
    entries, _, loads = _dynamic(data)
    names = [value for tag, value in entries if tag == 1]
    if not names:
        return []
    table = next(value for tag, value in entries if tag == 5)
    strings = next(table - v + o for v, o, n in loads if v <= table < v + n)
    return [data[strings + n:data.index(b"\0", strings + n)].decode() for n in names]


def forget_search_path(path):
    """Remove the folder an ELF file searches for libraries, which is Termux's own.

    Without this, a library missing from the copy would quietly be loaded from Termux.
    """
    data = bytearray(Path(path).read_bytes())
    entries, start, _ = _dynamic(data)
    keep = [e for e in entries if e[0] not in (RPATH, RUNPATH)]
    if keep == entries:
        return
    for i, e in enumerate(keep + [(0, 0)] * (len(entries) - len(keep))):
        struct.pack_into("<QQ", data, start + i * 16, *e)
    Path(path).write_bytes(data)


def _skip(folder, names):
    return [n for n in names if n in SKIP_DIRS or n.startswith("config-") or n.endswith(".a")
            or (n.endswith(".so") and n.startswith(SKIP_MODULES))]


def build(dest):
    dest = Path(dest)
    shutil.rmtree(dest, ignore_errors=True)
    lib = dest / "lib"
    (dest / "bin").mkdir(parents=True, mode=0o700)
    exe = dest / "bin/python3"
    shutil.copyfile(Path(sys.executable).resolve(), exe)
    exe.chmod(0o700)
    stdlib = Path(sysconfig.get_path("stdlib"))
    # Links are followed, so the copy holds only ordinary files.
    shutil.copytree(stdlib, lib / stdlib.name, ignore=_skip, copy_function=shutil.copyfile)
    source = Path(sys.base_prefix) / "lib"
    todo = [exe, *lib.rglob("*.so")]
    while todo:
        for name in needed(todo.pop()):
            # Libraries that aren't in Termux's folder belong to Android itself.
            if (source / name).exists() and not (lib / name).exists():
                shutil.copyfile(source / name, lib / name)
                todo.append(lib / name)
    for f in [exe, *lib.rglob("*.so*")]:
        forget_search_path(f)


def check(copy, run_py):
    """Try the copy before root is involved. Raises OSError if it doesn't stand on its own."""
    r = subprocess.run([str(Path(copy) / "bin/python3"), "-I", "-B", str(run_py), "verify-copy"],
                       capture_output=True, text=True, timeout=120,
                       env={"LD_LIBRARY_PATH": f"{copy}/lib", "TERMUX_FILES": str(C.TERMUX_FILES)})
    if r.returncode != 0:
        raise OSError(f"The copy of Python for the root side does not work:\n{(r.stderr or r.stdout).strip()[-1500:]}")
