"""Root capabilities. Each function returns plain data (dict/list/str) and is
shared by the MCP server (AI-callable) and the sentinel (autonomous rules)."""
import os
import re
import time
from datetime import datetime

from . import config as C
from .root import RootError, q, sh

# Apps and processes no tool or rule may stop, freeze or strip of permissions.
# config.json can add to this list but never remove from it.
PROTECTED = {
    "android", "init", "vold", "netd", "surfaceflinger", "system_server", "zygote", "zygote64",
    "magisk", "magiskd", "jarvis", "sentinel",
    "com.android.settings", "com.android.shell", "com.android.packageinstaller",
    "com.google.android.packageinstaller", "com.android.permissioncontroller",
    "com.google.android.permissioncontroller", "com.google.android.gms", "com.google.android.gsf",
    "com.android.webview", "com.google.android.webview", "com.android.bluetooth", "com.android.nfc",
    "com.topjohnwu.magisk", "me.weishu.kernelsu", "me.bmax.apatch", "com.resukisu.resukisu",
    "com.arcreactor.launcher",  # this repository's launcher
}
# These also cover everything below them, such as com.termux.boot.
PROTECTED_TREES = ("com.termux", "com.openjarvis", "com.android.systemui", "com.android.phone", "com.android.server",
                   "com.android.providers", "com.android.networkstack", "com.google.android.networkstack")
# The permissions Android itself asks the user about. Others, such as
# WRITE_SECURE_SETTINGS, would let an app change the phone behind the user's back.
GRANTABLE = {"android.permission." + p for p in """
    ACCEPT_HANDOVER ACCESS_BACKGROUND_LOCATION ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION
    ACCESS_MEDIA_LOCATION ACTIVITY_RECOGNITION ANSWER_PHONE_CALLS BLUETOOTH_ADVERTISE
    BLUETOOTH_CONNECT BLUETOOTH_SCAN BODY_SENSORS CALL_PHONE CAMERA GET_ACCOUNTS
    NEARBY_WIFI_DEVICES POST_NOTIFICATIONS PROCESS_OUTGOING_CALLS READ_CALENDAR READ_CALL_LOG
    READ_CONTACTS READ_EXTERNAL_STORAGE READ_MEDIA_AUDIO READ_MEDIA_IMAGES READ_MEDIA_VIDEO
    READ_PHONE_NUMBERS READ_PHONE_STATE READ_SMS RECEIVE_MMS RECEIVE_SMS RECORD_AUDIO SEND_SMS
    UWB_RANGING WRITE_CALENDAR WRITE_CALL_LOG WRITE_CONTACTS WRITE_EXTERNAL_STORAGE""".split()}
SHELL_UID = 2000  # the user that "adb shell" runs as
FIRST_APP_UID = 10000  # Android gives lower ids to the system itself

# ---------------------------------------------------------------- telemetry

def battery() -> dict:
    out = sh("dumpsys battery")
    d = {}
    for line in out.splitlines():
        if ":" in line:
            k, v = line.split(":", 1)
            d[k.strip().lower()] = v.strip()
    temp = d.get("temperature")
    return {
        "level": int(d["level"]) if d.get("level", "").isdigit() else None,
        "plugged": any(d.get(k) == "true" for k in ("ac powered", "usb powered", "wireless powered")),
        "status": d.get("status"),
        "temp_c": int(temp) / 10 if temp and temp.lstrip("-").isdigit() else None,
        "health": d.get("health"),
    }

def thermal() -> dict:
    zones = {}
    out = sh("for z in /sys/class/thermal/thermal_zone*; do "
             "echo \"$(cat $z/type 2>/dev/null)=$(cat $z/temp 2>/dev/null)\"; done")
    for line in out.splitlines():
        if "=" in line:
            t, v = line.rsplit("=", 1)
            if v.strip().lstrip("-").isdigit():
                val = int(v) / 1000 if abs(int(v)) > 1000 else int(v)
                if -30 < val < 150:
                    zones[t.strip() or "zone"] = val
    cpu = [v for k, v in zones.items() if re.search(r"cpu|tsens|soc|big|little", k, re.I)]
    return {"max_c": max(zones.values()) if zones else None,
            "cpu_max_c": max(cpu) if cpu else None, "zones": zones}

def memory() -> dict:
    m = {}
    for line in sh("cat /proc/meminfo").splitlines():
        k, _, v = line.partition(":")
        if v.split() and v.split()[0].isdigit():
            m[k] = int(v.split()[0]) // 1024
    return {"total_mb": m.get("MemTotal"), "avail_mb": m.get("MemAvailable"),
            "swap_free_mb": m.get("SwapFree")}

def storage() -> dict:
    out = sh("df -k /data | tail -1")
    parts = out.split()
    try:
        total, used, free = (int(parts[i]) / 1048576 for i in (1, 2, 3))
        return {"total_gb": round(total, 2), "used_gb": round(used, 2), "free_gb": round(free, 2)}
    except (IndexError, ValueError):
        return {"raw": out}

def cpu_load() -> dict:
    la = sh("cat /proc/loadavg").split()
    return {"load1": float(la[0]), "load5": float(la[1]), "load15": float(la[2])} if len(la) >= 3 else {}

def system_status() -> dict:
    s = {"time": datetime.now().isoformat(timespec="seconds")}
    for name, fn in (("battery", battery), ("thermal", thermal), ("memory", memory),
                     ("storage", storage), ("cpu", cpu_load)):
        try:
            s[name] = fn()
        except (RootError, ValueError, IndexError) as e:
            s[name] = {"error": str(e)}
    if isinstance(s.get("thermal"), dict):
        s["thermal"].pop("zones", None)
    try:
        s["uptime_h"] = round(float(sh("cat /proc/uptime").split()[0]) / 3600, 1)
    except (RootError, ValueError, IndexError):
        pass
    return s

# ---------------------------------------------------------------- processes

def top_processes(n: int = 10) -> list:
    out = sh(f"top -b -n 1 -o PID,USER,%CPU,%MEM,NAME -s 3 | head -{n + 7}")
    rows = []
    for line in out.splitlines():
        p = line.split()
        if len(p) >= 5 and p[0].isdigit():
            try:
                rows.append({"pid": int(p[0]), "user": p[1], "cpu": float(p[2]),
                             "mem": float(p[3]), "name": " ".join(p[4:])})
            except ValueError:
                continue
    return rows[:n]

def is_protected(name: str) -> bool:
    name = name.split("/")[-1].split(":")[0]
    return (name in PROTECTED or name in C.load()["protected"]
            or any(name == t or name.startswith(t + ".") for t in PROTECTED_TREES))

def in_use(name: str) -> bool:
    """True for the current home screen and keyboard, whatever they are called."""
    out = sh("cmd package resolve-activity --brief -a android.intent.action.MAIN "
             "-c android.intent.category.HOME | tail -1; settings get secure default_input_method")
    return name.split(":")[0] in {line.split("/")[0].strip() for line in out.splitlines() if "/" in line}

def termux_uid():
    try:
        return os.stat(C.TERMUX_FILES).st_uid
    except OSError:
        return None

def kill_process(pid: int) -> str:
    pid = int(pid)
    if pid < 1000:
        return f"refused: pid {pid} is protected"
    owner, _, cmd = sh(f"stat -c %u /proc/{pid} && tr '\\0' ' ' < /proc/{pid}/cmdline").partition("\n")
    cmd = cmd.strip()
    if not owner.isdigit() or not cmd:
        return f"pid {pid} not found"
    # App ids repeat every 100000 for each Android user. Termux's own processes
    # include OpenJarvis and any local model it runs.
    if (int(owner) % 100000 < FIRST_APP_UID or int(owner) == termux_uid()
            or any(is_protected(word) for word in cmd.split()) or in_use(cmd.split()[0])):
        return f"refused: {cmd!r} is protected"
    sh(f"kill -9 {pid}", check=True)
    return f"killed {pid} ({cmd})"

# ---------------------------------------------------------------- apps

PKG_RE = re.compile(r"[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+")

def _pkg(p: str) -> str:
    if not PKG_RE.fullmatch(p or ""):
        raise ValueError(f"invalid package name: {p!r}")
    return p

def list_packages(third_party_only: bool = True) -> list:
    out = sh("pm list packages " + ("-3" if third_party_only else ""))
    return sorted(l.split(":", 1)[1] for l in out.splitlines() if l.startswith("package:"))

def app_action(action: str, package: str) -> str:
    p = _pkg(package)
    if action in ("force_stop", "freeze") and (is_protected(p) or in_use(p)):
        return f"refused: {p} is protected"
    cmds = {
        "force_stop": f"am force-stop {q(p)}",
        "freeze": f"pm disable-user --user 0 {q(p)}",
        "unfreeze": f"pm enable {q(p)}",
        "launch": f"monkey -p {q(p)} -c android.intent.category.LAUNCHER 1",
        "clear_cache": f"for d in /data/data/{p}/cache /data/data/{p}/code_cache; do "
                       f"if [ -d $d ] && [ ! -L $d ]; then rm -rf $d/*; fi; done",
        "info": f"dumpsys package {q(p)} | grep -E 'versionName|firstInstallTime|lastUpdateTime|enabled=' | head -8",
    }
    if action not in cmds:
        return f"unknown action {action}; choose {sorted(cmds)}"
    user = None
    if action == "clear_cache":
        # Delete as the app itself, not as root. If the app swaps its cache folder
        # for a link to somewhere else, it can only lose its own files.
        owner = sh(f"stat -c %u /data/data/{p}")
        if not owner.isdigit() or int(owner) < FIRST_APP_UID:
            return f"no app data found for {p}"
        user = int(owner)
    return sh(cmds[action], timeout=30, check=True, user=user) or "ok"

def grant_permission(package: str, permission: str, grant: bool = True) -> str:
    p = _pkg(package)
    if permission not in GRANTABLE:
        raise ValueError(f"not an ordinary app permission: {permission!r}")
    if is_protected(p):
        return f"refused: {p} is protected"
    return sh(f"pm {'grant' if grant else 'revoke'} {q(p)} {q(permission)}", check=True) or "ok"

# ---------------------------------------------------------------- power / toggles

def set_toggle(name: str, on: bool) -> str:
    v = "enable" if on else "disable"
    cmds = {
        "wifi": f"svc wifi {v}",
        "bluetooth": f"cmd bluetooth_manager {v} || svc bluetooth {v}",
        "mobile_data": f"svc data {v}",
        "airplane": f"cmd connectivity airplane-mode {v}",
        "battery_saver": f"cmd power set-mode {1 if on else 0} || settings put global low_power {1 if on else 0}",
        "location": f"cmd location set-location-enabled {'true' if on else 'false'}",
        "dnd": f"cmd notification set_dnd {'priority' if on else 'off'}",
        "stay_awake": f"svc power stayon {'usb' if on else 'false'}",
    }
    if name not in cmds:
        return f"unknown toggle {name}; choose {sorted(cmds)}"
    sh(cmds[name], check=True)
    return f"{name} -> {'on' if on else 'off'}"

def set_brightness(level: int) -> str:
    level = max(1, min(255, int(level)))
    sh(f"settings put system screen_brightness_mode 0 && "
       f"settings put system screen_brightness {level}", check=True)
    return f"brightness {level}"

def cpu_governor(governor: str = "") -> dict:
    avail = sh("cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors").split()
    if governor:
        if governor not in avail:
            return {"error": f"{governor} not in {avail}"}
        sh(f"for c in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do echo {q(governor)} > $c || exit 1; done", check=True)
    cur = sh("cat /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor | sort -u").split()
    return {"current": cur, "available": avail}

def drop_caches() -> str:
    sh("sync; echo 3 > /proc/sys/vm/drop_caches", check=True)
    return "page cache dropped"

def trim_storage() -> str:
    return sh("pm trim-caches 999G", timeout=120, check=True) or "app caches trimmed"

def power(action: str) -> str:
    acts = {"lock": "input keyevent 223", "wake": "input keyevent 224",
            "reboot": "svc power reboot", "shutdown": "svc power shutdown"}
    if action not in acts:
        return f"choose {sorted(acts)}"
    sh(acts[action], check=True)
    return f"{action} issued"

# ---------------------------------------------------------------- network / security

def network_status() -> dict:
    return {
        "interfaces": sh("ip -brief addr | grep -v '^lo'"),
        "wifi": sh("dumpsys wifi | grep -m1 'mWifiInfo'")[:400],
        "default_route": sh("ip route get 1.1.1.1 2>/dev/null | head -1"),
        "dns": sh("getprop net.dns1; getprop net.dns2"),
    }

def listening_ports() -> list:
    out = sh("cat /proc/net/tcp /proc/net/tcp6 2>/dev/null")
    uid_ports = set()
    for line in out.splitlines()[1:]:
        p = line.split()
        if len(p) > 7 and p[3] == "0A":  # LISTEN
            port = int(p[1].rsplit(":", 1)[1], 16)
            local = p[1].rsplit(":", 1)[0]
            # 127.x.x.x, ::1, and 127.x.x.x written as an IPv6 address
            loopback = (local == "00000000000000000000000001000000"
                        or (local.endswith("7F") and (len(local) == 8 or local.startswith("0" * 16 + "FFFF0000"))))
            uid_ports.add((port, int(p[7]), loopback))
    pkgs = {}
    try:
        for l in sh("pm list packages -U").splitlines():
            m = re.match(r"package:(\S+) uid:(\d+)", l)
            if m:
                pkgs.setdefault(int(m.group(2)), m.group(1))
    except RootError:
        pass
    return sorted(({"port": p, "uid": u, "loopback_only": lb, "owner": pkgs.get(u, str(u))}
                   for p, u, lb in uid_ports), key=lambda x: x["port"])

def security_audit() -> dict:
    g = lambda c: sh(c).strip()
    return {
        "selinux": g("getenforce"),
        "adb_enabled": g("settings get global adb_enabled") == "1",
        "adb_wifi": g("getprop service.adb.tcp.port") not in ("", "-1", "0"),
        "unknown_sources_apps": g("appops query-op REQUEST_INSTALL_PACKAGES allow 2>/dev/null | head -20").split(),
        "accessibility_services": g("settings get secure enabled_accessibility_services"),
        "device_admins": re.findall(r"admin=\{?([^\s}]+)", g("dumpsys device_policy | grep -i 'admin='")),
        "notification_listeners": g("settings get secure enabled_notification_listeners"),
        "exposed_ports": [p for p in listening_ports() if not p["loopback_only"]],
        "patch_level": g("getprop ro.build.version.security_patch"),
    }

# ---------------------------------------------------------------- outputs

def notify(title: str, text: str, tag: str = "jarvis") -> str:
    # Android expects this from the shell user. No shell is involved, so the text can't be run.
    sh(["cmd", "notification", "post", "-S", "bigtext", "-t", str(title), tag, str(text)],
       check=True, user=SHELL_UID)
    return f"{title}: {text}"

def speak(text: str) -> str:
    tts = C.TERMUX_FILES / "usr/bin/termux-tts-speak"
    if not tts.exists():
        return "termux-tts-speak not installed (pkg install termux-api, plus the Termux:API app)"
    # This program belongs to Termux, so run it as Termux and never as root.
    sh([str(tts), "--", str(text)], timeout=60, check=True, user=termux_uid(),
       env={"PATH": f"{C.TERMUX_FILES}/usr/bin", "PREFIX": f"{C.TERMUX_FILES}/usr", "HOME": str(C.TERMUX_HOME)})
    return "spoken"

def screenshot(path: str = "") -> str:
    path = path or f"/sdcard/Pictures/jarvis_{int(time.time())}.png"
    # This writes as root, so never let it land outside shared storage.
    if ".." in path or not re.fullmatch(r"/(sdcard|storage/emulated/0)/[\w ./-]+\.png", path):
        raise ValueError("path must be a .png file under /sdcard/")
    sh(f"screencap -p {q(path)}", check=True)
    return path

def logcat(filter_: str = "", lines: int = 100) -> str:
    lines = max(10, min(1000, int(lines)))
    cmd = f"logcat -d -t {lines} *:W"
    if filter_:
        cmd += f" | grep -i -- {q(filter_)}"
    return sh(cmd, timeout=30)[-8000:]

def backup_now() -> str:
    cfg = C.load()["backup"]
    dest = cfg["dest"]
    out = f"{dest}/jarvis-{datetime.now():%Y%m%d-%H%M%S}.tar.gz"
    skip = " ".join(f"--exclude={q(x)}" for x in cfg["exclude"])
    # tar may complain about files that change while it reads them, so judge the
    # result by reading the archive back, and only then delete old backups.
    sh(f"umask 077; mkdir -p {q(dest)} || exit 1; set --; "
       f"for p in {' '.join(q(p) for p in cfg['paths'])}; do [ -e \"$p\" ] && set -- \"$@\" \"$p\"; done; "
       f"[ $# -gt 0 ] || {{ echo 'nothing to back up' >&2; exit 1; }}; "
       f"tar czf {q(out + '.part')} {skip} \"$@\" 2>/dev/null; "
       f"tar tzf {q(out + '.part')} >/dev/null && mv {q(out + '.part')} {q(out)} "
       f"|| {{ rm -f {q(out + '.part')}; echo 'backup could not be read back' >&2; exit 1; }}; "
       f"ls -1t {q(dest)}/jarvis-*.tar.gz | tail -n +{max(1, int(cfg['keep'])) + 1} "
       f"| while read -r f; do rm -f \"$f\"; done", timeout=600, check=True)
    return out

def root_shell(cmd: str, timeout: int = 30) -> str:
    cfg = C.load()
    if cfg["allow_root_shell"] is not True:
        return "root_shell disabled. Set \"allow_root_shell\": true in the root settings (rootctl config) to enable."
    low = cmd.lower()
    for bad in cfg["shell_denylist"]:
        if bad in low:
            return f"refused: matches denylist pattern {bad!r}"
    return sh(cmd, timeout=min(int(timeout), 120))[-8000:]
