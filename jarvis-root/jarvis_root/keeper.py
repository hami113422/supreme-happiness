"""Keeps OpenJarvis running. Runs as the normal Termux user, never as root.

Root never starts OpenJarvis. The files it created would carry the wrong SELinux
label, and OpenJarvis could not write to them the next time it ran normally.
"""
import fcntl
import os
import subprocess
import time

from . import client, config as C, events, ports

EVERY = 15            # seconds between checks
WAIT_FOR_TOOLS = 120  # how long OpenJarvis waits for the root tool server at startup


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
    def __init__(self, now=time.time, spawn=spawn, processes=processes, port_state=ports.state):
        self.now, self.spawn, self.processes, self.port_state = now, spawn, processes, port_state
        self.jarvis = Backoff()
        self.began = now()
        self.children = []
        self.port_taken = False

    def tick(self):
        cfg = C.load()
        (C.HOME / "keeper.heartbeat").write_text(str(int(self.now())))
        self.children = [c for c in self.children if c is not None and c.poll() is None]
        if self.may_start_jarvis(int(cfg["mcp"]["port"])):
            self.keep_jarvis_up(cfg)

    def may_start_jarvis(self, port):
        state = self.port_state(port, (C.HOME / "mcp-token").read_text().strip())
        if state == "other":
            # OpenJarvis would send the root token to that app.
            if not self.port_taken:  # say it once, not every 15 seconds
                events.log("error", f"another app is using port {port}, so OpenJarvis won't be started. "
                                    "Run the installer again to move to a free port.")
            self.port_taken = True
            return False
        self.port_taken = False
        # OpenJarvis looks for tools only as it starts, so let them come up first.
        return state == "ours" or self.now() - self.began >= WAIT_FOR_TOOLS

    def keep_jarvis_up(self, cfg):
        w = cfg["watchdog"]
        if not w["enabled"] or not w["start_cmd"] or (C.HOME / "DISABLED").exists():
            return
        if any(w["process_match"] in p for p in self.processes()):
            self.jarvis.healthy(self.now())
        elif self.jarvis.may_start(self.now()):
            self.children.append(self.spawn(w["start_cmd"], "jarvis.log"))
            events.log("action", "OpenJarvis was not running, started it")
            if cfg["notify"]:
                try:
                    client.notify("Jarvis", "OpenJarvis was not running, so I started it")
                except (OSError, client.ToolError) as e:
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
