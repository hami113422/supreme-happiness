"""Autonomous sentinel: runs forever as root, observes the phone and acts on rules.

Rules (all thresholds in config.json):
  battery    - auto battery-saver below N%, off again above M% or when charging; critical alert
  thermal    - hot: powersave governor + kill top non-protected CPU hog; critical: alert + dim
  memory     - low available RAM: drop caches
  storage    - low free space: trim app caches
  apps       - alert on newly installed / removed apps (diff vs baseline)
  ports      - alert on new non-loopback listening ports
  backup     - nightly rotated backup at configured hour
  watchdog   - keep OpenJarvis server alive, restart if it dies
Each rule has a cooldown so it never spams or thrashes.
"""
import os, signal, subprocess, sys, time
from datetime import datetime

from . import caps, events, config as C
from .root import RootError

COOLDOWN = {"battery_crit": 1800, "thermal": 300, "thermal_crit": 600, "memory": 600,
            "storage": 3600, "watchdog": 60}

class Sentinel:
    def __init__(self, cfg=None, now=time.time):
        self.cfg = cfg or C.load()
        self.state = events.load_state()
        self.now = now
        self.state.setdefault("last", {})

    # ------------------------------------------------------------ helpers
    def ready(self, key):
        return self.now() - self.state["last"].get(key, 0) >= COOLDOWN.get(key, 0)

    def mark(self, key):
        self.state["last"][key] = self.now()

    def alert(self, title, text, kind="alert"):
        events.log(kind, f"{title}: {text}")
        if self.cfg.get("notify"):
            caps.notify(f"Jarvis · {title}", text)
        if self.cfg.get("speak_alerts") and kind == "alert":
            caps.speak(f"{title}. {text}")

    def act(self, what):
        events.log("action", what)

    # ------------------------------------------------------------ rules
    def rule_battery(self, b):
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
            try:
                caps.cpu_governor("powersave")
                self.state["throttled"] = True
            except RootError:
                pass
            for p in caps.top_processes(5):
                if p["cpu"] > 30 and p["pid"] >= 1000 and not caps.is_protected(p["name"]):
                    self.act(caps.kill_process(p["pid"]) + f" (cpu {p['cpu']}% at {temp:.0f}°C)")
                    break
            self.alert("Thermal", f"{temp:.0f}°C — CPU set to powersave")
        elif self.state.get("throttled") and temp < c["hot_c"] - 5:
            gov = self.state.get("normal_governor", "schedutil")
            try:
                caps.cpu_governor(gov)
            except RootError:
                pass
            self.state["throttled"] = False
            self.act(f"cooled to {temp:.0f}°C, governor restored to {gov}")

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

    def rule_watchdog(self):
        w = self.cfg["watchdog"]
        if not w["enabled"] or not self.ready("watchdog"):
            return
        self.mark("watchdog")
        from .root import sh
        if w["process_match"] in sh("ps -A -o ARGS 2>/dev/null || ps -ef"):
            return
        prefix = "/data/data/com.termux/files/usr"
        uid = sh("stat -c %u /data/data/com.termux").strip()
        cmd = (f"su {uid} -c 'export PREFIX={prefix} HOME={prefix}/../home "
               f"PATH={prefix}/bin:$PATH LD_PRELOAD={prefix}/lib/libtermux-exec.so; "
               f"cd ~; nohup {w['start_cmd']} >> ~/.jarvis-root/jarvis.log 2>&1 &'")
        subprocess.Popen(["/system/bin/sh", "-c", cmd] if os.geteuid() == 0 else ["su", "-c", cmd])
        self.alert("Watchdog", "OpenJarvis was down — restarted", kind="action")

    # ------------------------------------------------------------ loop
    def tick(self):
        self.cfg = C.load()  # hot-reload config each tick
        steps = [("battery", lambda: self.rule_battery(caps.battery())),
                 ("thermal", lambda: self.rule_thermal(caps.thermal())),
                 ("memory", lambda: self.rule_memory(caps.memory())),
                 ("storage", lambda: self.rule_storage(caps.storage())),
                 ("apps", self.rule_apps), ("ports", self.rule_ports),
                 ("backup", self.rule_backup), ("watchdog", self.rule_watchdog)]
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
            for _ in range(int(self.cfg["loop_seconds"])):
                if stop["v"]:
                    break
                time.sleep(1)
        events.log("info", "sentinel stopped")


def main():
    if len(sys.argv) > 1 and sys.argv[1] == "once":
        Sentinel().tick()
        print("tick done")
    else:
        Sentinel().run()

if __name__ == "__main__":
    main()
