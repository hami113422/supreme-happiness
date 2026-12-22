"""Make a self-contained copy of Python for the root side.

If root ran Termux's own Python, any program in Termux could edit that Python and
become root. So root gets a copy, which root-install.sh moves to a folder that only
root can write to. This file runs in Termux and collects the copy: the program, the
standard library, and every shared library those need.
"""
import shutil
import struct
import sys
import sysconfig
from pathlib import Path

SKIP_DIRS = {"site-packages", "dist-packages", "__pycache__", "test", "tests", "idlelib", "tkinter", "turtledemo",
             "ensurepip", "lib2to3", "pydoc_data"}
SKIP_MODULES = ("_tkinter", "_sqlite3", "_curses", "readline", "_dbm", "_gdbm", "_test", "_xx", "xx", "_ctypes_test")


def needed(path):
    """Names of the shared libraries an ELF file asks for."""
    data = Path(path).read_bytes()
    if data[:4] != b"\x7fELF":
        return []
    if data[4:6] != b"\x02\x01":
        raise OSError("only 64-bit phones are supported")
    phoff, = struct.unpack_from("<Q", data, 32)
    size, count = struct.unpack_from("<HH", data, 54)
    loads, dynamic = [], None
    for i in range(count):
        kind, _, offset, vaddr, _, filesz = struct.unpack_from("<IIQQQQ", data, phoff + i * size)
        if kind == 1:
            loads.append((vaddr, offset, filesz))
        elif kind == 2:
            dynamic = (offset, filesz)
    if not dynamic:
        return []
    names, strings = [], 0
    for at in range(dynamic[0], dynamic[0] + dynamic[1], 16):
        tag, value = struct.unpack_from("<QQ", data, at)
        if tag == 0:
            break
        if tag == 1:
            names.append(value)
        elif tag == 5:
            strings = next(value - v + o for v, o, n in loads if v <= value < v + n)
    return [data[strings + n:data.index(b"\0", strings + n)].decode() for n in names]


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
