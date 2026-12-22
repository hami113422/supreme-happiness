"""Settings: the defaults below, merged with config.json.

There are two config.json files. The root side reads only its own, in
/data/adb/jarvis-root/state, so nothing in Termux can loosen the safety limits.
The Termux side reads ~/.jarvis-root/config.json for the port and the watchdog.
"""
import copy
import json
import os
from pathlib import Path

TERMUX_FILES = Path(os.environ.get("TERMUX_FILES", "/data/data/com.termux/files"))
TERMUX_HOME = TERMUX_FILES / "home"
HOME = Path(os.environ.get("JARVIS_ROOT_HOME", TERMUX_HOME / ".jarvis-root"))

DEFAULTS = {
    "loop_seconds": 60,
    "battery": {"saver_on_below": 20, "saver_off_above": 40, "critical_below": 8},
    # Chip temperatures, not battery temperatures: 50-70 C is normal under load.
    "thermal": {"hot_c": 75.0, "critical_c": 90.0},
    "storage": {"min_free_gb": 3.0},
    "memory": {"min_avail_mb": 400},
    "backup": {
        "enabled": True, "hour": 3, "keep": 7,
        # Readable by root only. The backup holds OpenJarvis's API keys, so it must
        # not go to /sdcard, where any app with storage access could read it.
        "dest": "/data/adb/jarvis-root/backups",
        "paths": [str(TERMUX_HOME / ".openjarvis")],
        "exclude": [".venv", "src", "cache", "models", "node_modules"],
    },
    "security": {"watch_new_apps": True, "watch_ports": True},
    "watchdog": {
        "enabled": True,
        "process_match": "jarvis serve",
        "start_cmd": "",  # filled in by the installer; empty means never start it
    },
    "mcp": {"port": 8765},
    # Extra app or process names to protect, on top of the built-in list in caps.py.
    "protected": [],
    # Lets the AI run any root command. Off unless this is exactly true.
    "allow_root_shell": False,
    # Catches accidents only. It is not a sandbox.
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
    """Current settings. A broken config.json gives the defaults plus an "_error" note."""
    cfg = copy.deepcopy(DEFAULTS)
    p = HOME / "config.json"
    if p.exists():
        try:
            over = json.loads(p.read_text())
            if not isinstance(over, dict):
                raise ValueError("expected a JSON object")
            _merge(cfg, over)
        except (OSError, ValueError) as e:
            cfg["_error"] = f"config.json ignored, using defaults: {e}"
    return cfg
