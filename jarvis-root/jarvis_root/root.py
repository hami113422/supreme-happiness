"""Run commands as root. Uses `su -c` unless we are already uid 0."""
import os, shlex, subprocess

TERMUX_BIN = "/data/data/com.termux/files/usr/bin"

class RootError(RuntimeError):
    pass

def sh(cmd: str, timeout: int = 20, check: bool = False) -> str:
    if os.geteuid() == 0:
        argv = ["/system/bin/sh", "-c", cmd] if os.path.exists("/system/bin/sh") else ["sh", "-c", cmd]
    else:
        argv = ["su", "-c", cmd]
    try:
        r = subprocess.run(argv, capture_output=True, text=True, timeout=timeout)
    except FileNotFoundError as e:
        raise RootError(f"root not available: {e}")
    except subprocess.TimeoutExpired:
        raise RootError(f"timeout after {timeout}s: {cmd}")
    if check and r.returncode != 0:
        raise RootError(f"exit {r.returncode}: {r.stderr.strip() or r.stdout.strip()}")
    return (r.stdout + (r.stderr if r.returncode else "")).strip()

def q(s: str) -> str:
    return shlex.quote(str(s))

def has_root() -> bool:
    try:
        return sh("id -u", timeout=10).strip().endswith("0")
    except RootError:
        return False
