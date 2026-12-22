"""Keeps OpenJarvis running. Runs as the normal Termux user, never as root.

If root started OpenJarvis, the files it created would carry the wrong SELinux
label and OpenJarvis could not write to them the next time it ran normally.
So the root sentinel watches the phone, and this small loop restarts OpenJarvis.
"""
import fcntl
import os
import socket
import subprocess
import sys
import time

from . import caps, config as C, events
from .root import RootError

EVERY = 15  # seconds
MCP_CMD = [sys.executable, "-m", "jarvis_root.mcp_server", "--http"]


def spawn(cmd, log):
    """Start a long-running program that outlives this one."""
    with open(C.HOME / log, "ab") as out:
        return subprocess.Popen(cmd, shell=isinstance(cmd, str), stdin=subprocess.DEVNULL, stdout=out,
                                stderr=out, start_new_session=True, cwd=C.TERMUX_HOME)


def processes():
    """Command lines of this user's processes."""
    out = []
    for pid in filter(str.isdigit, os.listdir("/proc")):
        try:
            with open(f"/proc/{pid}/cmdline", "rb") as fh:
                out.append(fh.read().replace(b"\0", b" ").decode("utf-8", "replace"))
        except OSError:
            continue
    return out


def listening(port):
    with socket.socket() as s:
        s.settimeout(1)
        return s.connect_ex(("127.0.0.1", int(port))) == 0


class Backoff:
    """Waits 1, 2, 4 ... up to 30 minutes between restarts, and resets after 5 good minutes."""

    def __init__(self):
        self.wait, self.last, self.up_since = 60, None, None

    def healthy(self, now):
        self.up_since = self.up_since or now
        if now - self.up_since > 300:
            self.wait = 60

    def may_start(self, now):
        self.up_since = None
        if self.last is None:
            self.last = now
            return True
        if now - self.last < self.wait:
            return False
        self.wait, self.last = min(self.wait * 2, 1800), now
        return True


class Keeper:
    def __init__(self, now=time.time, spawn=spawn, processes=processes, listening=listening):
        self.now, self.spawn, self.processes, self.listening = now, spawn, processes, listening
        self.jarvis, self.mcp = Backoff(), Backoff()
        self.children = []

    def start(self, cmd, log):
        self.children.append(self.spawn(cmd, log))

    def tick(self):
        cfg = C.load()
        (C.HOME / "keeper.heartbeat").write_text(str(int(self.now())))
        self.children = [c for c in self.children if c is not None and c.poll() is None]
        if cfg["mcp"]["transport"] == "http" and not self.keep_tools_up(cfg["mcp"]["port"]):
            return  # OpenJarvis looks for tools only as it starts, so they come first
        self.keep_jarvis_up(cfg)

    def keep_tools_up(self, port):
        if self.listening(port):
            self.mcp.healthy(self.now())
            return True
        if self.mcp.may_start(self.now()):
            self.start(MCP_CMD, "mcp.log")
            events.log("action", "started the root tool server")
        return False

    def keep_jarvis_up(self, cfg):
        w = cfg["watchdog"]
        if not w["enabled"] or not w["start_cmd"] or (C.HOME / "DISABLED").exists():
            return
        if any(w["process_match"] in p for p in self.processes()):
            self.jarvis.healthy(self.now())
        elif self.jarvis.may_start(self.now()):
            self.start(w["start_cmd"], "jarvis.log")
            events.log("action", "OpenJarvis was not running, started it")
            if cfg["notify"]:
                try:
                    caps.notify("Jarvis", "OpenJarvis was not running, so I started it")
                except RootError as e:
                    events.log("error", f"notification failed: {e}")


def main():
    events.WRITER = "keeper"
    C.HOME.mkdir(parents=True, exist_ok=True)
    lock = open(C.HOME / "keeper.lock", "w")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        print("keeper is already running")
        return
    k = Keeper()
    while True:
        try:
            k.tick()
        except Exception as e:
            events.log("error", f"keeper: {type(e).__name__}: {e}")
        time.sleep(EVERY)


if __name__ == "__main__":
    main()
