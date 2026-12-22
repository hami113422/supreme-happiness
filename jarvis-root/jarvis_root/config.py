"""Config: defaults merged with ~/.jarvis-root/config.json (or $JARVIS_ROOT_HOME)."""
import json, os, copy
from pathlib import Path

HOME = Path(os.environ.get("JARVIS_ROOT_HOME", "/data/data/com.termux/files/home/.jarvis-root"))

DEFAULTS = {
    "loop_seconds": 60,
    "battery": {"saver_on_below": 20, "saver_off_above": 40, "critical_below": 8},
    "thermal": {"hot_c": 45.0, "critical_c": 50.0},
    "storage": {"min_free_gb": 3.0},
    "memory": {"min_avail_mb": 400},
    "backup": {
        "enabled": True, "hour": 3, "keep": 7,
        "dest": "/sdcard/JarvisBackups",
        "paths": ["/data/data/com.termux/files/home/.openjarvis",
                  "/data/data/com.termux/files/home/.jarvis-root/state.json"],
    },
    "security": {"watch_new_apps": True, "watch_ports": True},
    "watchdog": {
        "enabled": True,
        "process_match": "jarvis serve",
        "start_cmd": "jarvis serve --host 127.0.0.1 --port 8000",
    },
    # Never killed / frozen by any tool or rule.
    "protected": ["system_server", "zygote", "zygote64", "surfaceflinger", "magisk",
                  "com.android.phone", "com.android.systemui", "com.termux",
                  "com.topjohnwu.magisk", "init", "vold", "netd", "sentinel", "jarvis"],
    # Free-form root shell for the AI: OFF by default. Turn on deliberately.
    "allow_root_shell": False,
    "shell_denylist": ["rm -rf /", "mkfs", "dd if=", "> /dev/block", "wipe", "fastboot",
                       "reboot recovery", "/dev/block/", "format", "setprop persist.sys.usb"],
    "notify": True,
    "speak_alerts": False,
}

def _merge(base, over):
    for k, v in over.items():
        if isinstance(v, dict) and isinstance(base.get(k), dict):
            _merge(base[k], v)
        else:
            base[k] = v
    return base

def load():
    cfg = copy.deepcopy(DEFAULTS)
    p = HOME / "config.json"
    if p.exists():
        try:
            _merge(cfg, json.loads(p.read_text()))
        except Exception:
            pass
    return cfg
