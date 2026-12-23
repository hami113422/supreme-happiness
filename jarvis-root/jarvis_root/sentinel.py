"""Always-on sentinel. Runs as root, checks the phone every minute and acts on rules.

  battery  battery saver on when low, off again when charged; dims at critical
  thermal  hot: CPU to powersave and stop the busiest ordinary app; undone when cool
  memory   drops caches when little RAM is left
  storage  trims app caches when little space is left
  apps     alerts on newly installed apps
  ports    alerts on new TCP ports open to the network
  backup   nightly backup
  tools    alerts when the tool server is down or another app has its port
  keeper   alerts when the Termux-side keeper, which restarts OpenJarvis, is gone

Every threshold is in config.json. Cooldowns stop rules from repeating too often.
"""
import os
import signal
import time
from datetime import datetime

from . import caps, config as C, events, ports
from .root import RootError

COOLDOWN = {"battery_crit": 1800, "thermal": 300, "thermal_crit": 600, "memory": 600,
            "storage": 3600, "keeper": 6 * 3600, "tools": 6 * 3600}
KEEPER_SILENT = 300  # seconds without a heartbeat before the keeper counts as gone


class Sentinel:
    def __init__(self, cfg=None, now=time.time):
        self.cfg = cfg or C.load()
        self.state = events.load_state()
        self.now = now
        self.state.setdefault("last", {})
        self.started = now()
        self.config_error = None
        self.tools_missed = 0

    # ------------------------------------------------------------ helpers
    def ready(self, key):
        return self.now() - self.state["last"].get(key, 0) >= COOLDOWN.get(key, 0)

    def mark(self, key):
        self.state["last"][key] = self.now()

    def alert(self, title, text, kind="alert"):
        events.log(kind, f"{title}: {text}")
        if self.cfg.get("notify"):
            try:
                caps.notify(f"Jarvis · {title}", text)
            except RootError as e:
                events.log("error", f"notification failed: {e}")
        if self.cfg.get("speak_alerts") and kind == "alert":
            caps.speak(f"{title}. {text}")

    def act(self, what):
        events.log("action", what)

    # ------------------------------------------------------------ rules
    def rule_battery(self, b):
        if b.get("level") is None:
            return
        c = self.cfg["battery"]
        saver = self.state.get("auto_saver", False)
        if not b["plugged"] and b["level"] <= c["saver_on_below"] and not saver:
            caps.set_toggle("battery_saver", True)
            self.state["auto_saver"] = True
            self.alert("Power", f"Battery {b['level']}% — battery saver engaged")
        elif saver and (b["plugged"] or b["level"] >= c["saver_off_above"]):
            caps.set_toggle("battery_saver", False)
            self.state["auto_saver"] = False
            self.act(f"battery saver released at {b['level']}%")
        if not b["plugged"] and b["level"] <= c["critical_below"] and self.ready("battery_crit"):
            self.mark("battery_crit")
            caps.set_brightness(30)
            self.alert("Power critical", f"{b['level']}% left. Dimmed screen. Plug in.")

    def rule_thermal(self, t):
        c = self.cfg["thermal"]
        temp = t.get("cpu_max_c") or t.get("max_c")
        if temp is None:
            return
        if temp >= c["critical_c"] and self.ready("thermal_crit"):
            self.mark("thermal_crit")
            caps.set_brightness(40)
            self.alert("Thermal critical", f"{temp:.0f}°C — dimmed screen, throttling")
        if temp >= c["hot_c"] and self.ready("thermal"):
            self.mark("thermal")
            done = "could not switch the CPU to powersave"
            try:
                if "error" not in caps.cpu_governor("powersave"):
                    self.state["throttled"] = True
                    done = "CPU set to powersave"
            except RootError:
                pass
            for p in caps.top_processes(5):
                if p["cpu"] > 30 and p["pid"] >= 1000 and not caps.is_protected(p["name"]):
                    result = caps.kill_process(p["pid"])
                    if result.startswith("killed"):
                        self.act(f"{result} (cpu {p['cpu']}% at {temp:.0f}°C)")
                        break
            self.alert("Thermal", f"{temp:.0f}°C — {done}")
        elif self.state.get("throttled") and temp < c["hot_c"] - 10:
            self.unthrottle(f"cooled to {temp:.0f}°C")

    def unthrottle(self, why):
        gov = self.state.get("normal_governor", "schedutil")
        caps.cpu_governor(gov)
        self.state["throttled"] = False
        self.act(f"{why}, governor restored to {gov}")

    def rule_memory(self, m):
        if (m.get("avail_mb") or 1e9) < self.cfg["memory"]["min_avail_mb"] and self.ready("memory"):
            self.mark("memory")
            self.act(caps.drop_caches() + f" (avail {m['avail_mb']} MB)")

    def rule_storage(self, s):
        if s.get("free_gb", 1e9) < self.cfg["storage"]["min_free_gb"] and self.ready("storage"):
            self.mark("storage")
            caps.trim_storage()
            self.alert("Storage", f"Only {s['free_gb']} GB free — trimmed app caches")

    def rule_apps(self):
        if not self.cfg["security"]["watch_new_apps"]:
            return
        now = set(caps.list_packages(third_party_only=True))
        if not now:
            return  # the package manager did not answer
        base = set(self.state.get("apps", []))
        if base:
            for p in sorted(now - base):
                self.alert("Security", f"New app installed: {p}")
            for p in sorted(base - now):
                events.log("info", f"app removed: {p}")
        self.state["apps"] = sorted(now)

    def rule_ports(self):
        if not self.cfg["security"]["watch_ports"]:
            return
        cur = {f"{p['port']}/{p['owner']}" for p in caps.listening_ports() if not p["loopback_only"]}
        base = set(self.state.get("ports", []))
        if "ports" in self.state:
            for p in sorted(cur - base):
                self.alert("Security", f"New exposed port {p}")
        self.state["ports"] = sorted(cur)

    def rule_backup(self):
        c = self.cfg["backup"]
        today = datetime.fromtimestamp(self.now()).strftime("%Y-%m-%d")
        hour = datetime.fromtimestamp(self.now()).hour
        if c["enabled"] and hour == c["hour"] and self.state.get("backup_day") != today:
            self.state["backup_day"] = today
            self.act("backup -> " + caps.backup_now())

    def rule_keeper(self):
        try:
            seen = (C.TERMUX_HOME / ".jarvis-root/keeper.heartbeat").lstat().st_mtime
        except OSError:
            return  # never started, so there is nothing to miss
        now = self.now()
        if now - max(seen, self.started) > KEEPER_SILENT and self.ready("keeper"):
            self.mark("keeper")
            self.alert("Keeper stopped", "OpenJarvis won't be restarted if it stops. "
                                         "Open Termux and run: jarvisctl start")

    def rule_tools(self):
        port = int(self.cfg["mcp"]["port"])
        state = ports.state(port, (C.HOME / "mcp-token").read_text().strip())
        self.tools_missed = 0 if state == "ours" else self.tools_missed + 1
        if self.tools_missed >= 3 and self.ready("tools"):  # give it time to start
            self.mark("tools")
            why = f"Another app is using port {port}" if state == "other" else "The tool server is not running"
            self.alert("Root tools are off", f"{why}. Running the installer again fixes most causes.")

    def release(self):
        """Undo temporary changes, so stopping never leaves the phone slow or in battery saver."""
        for key, undo in (("throttled", lambda: self.unthrottle("sentinel stopping")),
                          ("auto_saver", lambda: caps.set_toggle("battery_saver", False))):
            if self.state.get(key):
                try:
                    undo()
                    self.state[key] = False
                except (RootError, OSError) as e:
                    events.log("error", f"could not undo {key}: {e}")
        events.save_state(self.state)

    # ------------------------------------------------------------ loop
    def tick(self):
        self.cfg = C.load()  # picks up edits to config.json without a restart
        if self.cfg.get("_error") != self.config_error:
            self.config_error = self.cfg.get("_error")
            if self.config_error:
                self.alert("Settings", self.config_error)
        steps = [("battery", lambda: self.rule_battery(caps.battery())),
                 ("thermal", lambda: self.rule_thermal(caps.thermal())),
                 ("memory", lambda: self.rule_memory(caps.memory())),
                 ("storage", lambda: self.rule_storage(caps.storage())),
                 ("apps", self.rule_apps), ("ports", self.rule_ports),
                 ("backup", self.rule_backup), ("tools", self.rule_tools), ("keeper", self.rule_keeper)]
        for name, fn in steps:
            try:
                fn()
            except Exception as e:  # one broken rule never stops the others
                events.log("error", f"rule {name}: {type(e).__name__}: {e}")
        self.state["heartbeat"] = self.now()
        events.save_state(self.state)

    def run(self):
        if "normal_governor" not in self.state:
            try:
                self.state["normal_governor"] = caps.cpu_governor()["current"][0]
            except Exception:
                pass
        events.log("info", f"sentinel started pid={os.getpid()}")
        stop = {"v": False}
        signal.signal(signal.SIGTERM, lambda *_: stop.__setitem__("v", True))
        while not stop["v"]:
            self.tick()
            for _ in range(max(10, int(self.cfg["loop_seconds"]))):
                if stop["v"]:
                    break
                time.sleep(1)
        self.release()
        events.log("info", "sentinel stopped")


def main():
    events.WRITER = "sentinel"
    Sentinel().run()
