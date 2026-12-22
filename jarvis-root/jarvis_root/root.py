"""Run Android commands as root, through `su` unless we are already root."""
import os
import shlex
import shutil
import subprocess

SYSTEM_PATH = "/system/bin:/system/xbin:/vendor/bin:/debug_ramdisk:/sbin:/data/adb/ksu/bin:/data/adb/ap/bin"


class RootError(RuntimeError):
    pass


def clean_env():
    """Termux's library settings break Android's own programs, and its PATH hides them."""
    env = {k: v for k, v in os.environ.items()
           if k not in ("LD_PRELOAD", "LD_LIBRARY_PATH") and not k.startswith("PYTHON")}
    env["PATH"] = SYSTEM_PATH + ":" + env.get("PATH", "")
    return env


def _argv(cmd):
    if os.geteuid() == 0 and os.path.exists("/system/bin/sh"):
        return ["/system/bin/sh", "-c", cmd]
    # Prefer the real su over Termux's wrapper script of the same name.
    su = next((p for p in ("/system/bin/su", "/system/xbin/su", "/debug_ramdisk/su", "/sbin/su",
                           "/data/adb/ksu/bin/su") if os.access(p, os.X_OK)), None)
    return [su or shutil.which("su") or "su", "-c", cmd]


def run(cmd, timeout=20):
    """Returns (exit code, stdout, stderr)."""
    try:
        r = subprocess.run(_argv(cmd), capture_output=True, text=True, errors="replace",
                           timeout=timeout, env=clean_env(), stdin=subprocess.DEVNULL)
    except OSError as e:
        raise RootError(f"root not available: {e}") from e
    except subprocess.TimeoutExpired as e:
        raise RootError(f"timeout after {timeout}s: {cmd}") from e
    return r.returncode, r.stdout, r.stderr


def sh(cmd, timeout=20, check=False):
    """Output of a root command. With check=True a failing command raises RootError."""
    code, out, err = run(cmd, timeout)
    if check and code != 0:
        raise RootError(f"exit {code}: {err.strip() or out.strip()}")
    return (out + (err if code else "")).strip()


def q(s):
    return shlex.quote(str(s))
