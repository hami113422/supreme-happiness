"""Run Android commands. Only used by the root side, which is already root."""
import os
import shlex
import subprocess

SHELL = "/system/bin/sh"
SYSTEM_PATH = "/system/bin:/system/xbin:/vendor/bin"


class RootError(RuntimeError):
    pass


def clean_env():
    """Only Android's own programs and libraries. Anything from Termux could be tampered with."""
    env = {k: v for k, v in os.environ.items()
           if not k.startswith(("LD_", "PYTHON")) and k not in ("PREFIX", "TERMUX_FILES")}
    env["PATH"] = SYSTEM_PATH
    return env


def run(cmd, timeout=20, user=None, env=None):
    """Runs shell text, or a list without a shell. Returns (exit code, stdout, stderr)."""
    who = {} if user is None else {"user": user, "group": user, "extra_groups": []}
    try:
        r = subprocess.run([SHELL, "-c", cmd] if isinstance(cmd, str) else cmd, capture_output=True, text=True,
                           errors="replace", timeout=timeout, env={**clean_env(), **(env or {})},
                           stdin=subprocess.DEVNULL, cwd="/", **who)
    except (OSError, subprocess.SubprocessError) as e:
        if isinstance(e, subprocess.TimeoutExpired):
            raise RootError(f"timeout after {timeout}s: {cmd}") from e
        raise RootError(f"could not run {cmd!r}: {e}") from e
    return r.returncode, r.stdout, r.stderr


def sh(cmd, timeout=20, check=False, user=None, env=None):
    """Output of a command. With check=True a failing command raises RootError."""
    code, out, err = run(cmd, timeout, user, env)
    if check and code != 0:
        raise RootError(f"exit {code}: {err.strip() or out.strip()}")
    return (out + (err if code else "")).strip()


def q(s):
    return shlex.quote(str(s))
