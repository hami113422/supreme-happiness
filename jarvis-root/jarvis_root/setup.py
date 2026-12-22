"""The part of install.sh and uninstall.sh that works on files. Run by those scripts."""
import argparse
import json
import os
import secrets
import sys
from pathlib import Path

from . import config as C, detect, register

JARVIS_PORT = 8000
STATE = "install.json"


def write_private(path, text):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as fh:
        fh.write(text)
    os.chmod(path, 0o600)


def locate(args):
    return detect.choose(detect.find(Path.home(), os.environ["PREFIX"]), args.distro, args.openjarvis_dir)


def user_settings():
    p = C.HOME / "config.json"
    if not p.exists():
        return {}
    cfg = json.loads(p.read_text())
    if not isinstance(cfg, dict):
        raise ValueError("expected a JSON object")
    return cfg


def server_entry(found, token):
    if found.kind == "termux":
        return {"name": register.NAME, "command": f"{os.environ['PREFIX']}/bin/jarvis-root-mcp", "args": []}
    port = user_settings().get("mcp", {}).get("port", C.DEFAULTS["mcp"]["port"])
    return {"name": register.NAME, "url": f"http://127.0.0.1:{port}/mcp", "token": token}


def check(args):
    """Everything that can go wrong, tried before the installer changes anything."""
    found = locate(args)
    user_settings()
    register.register(found.config_dir / "config.toml", server_entry(found, "x"), found.rootfs, dry_run=True)
    print(f"  OpenJarvis: {found.label}, settings in {found.config_dir}")


def install(args):
    found = locate(args)
    C.HOME.mkdir(parents=True, exist_ok=True)
    token_file = C.HOME / "mcp-token"
    if not token_file.exists():
        write_private(token_file, secrets.token_urlsafe(32))

    # Only what depends on this phone goes in config.json. Everything else stays a
    # default, so later versions can improve it.
    cfg = user_settings()
    cfg.setdefault("mcp", {})["transport"] = "stdio" if found.kind == "termux" else "http"
    cfg.setdefault("watchdog", {}).setdefault("start_cmd", "")
    old = json.loads((C.HOME / STATE).read_text()) if (C.HOME / STATE).exists() else {}
    if cfg["watchdog"]["start_cmd"] in ("", old.get("start_cmd")):  # keep a command the user wrote
        cfg["watchdog"]["start_cmd"] = found.start_cmd(JARVIS_PORT) or ""
    cfg.setdefault("backup", {})["paths"] = [str(found.config_dir)]
    write_private(C.HOME / "config.json", json.dumps(cfg, indent=2) + "\n")

    if old and old["config"] != str(found.config_dir / "config.toml"):
        register.unregister(old["config"], old["rootfs"])  # OpenJarvis moved
    notes = register.register(found.config_dir / "config.toml",
                              server_entry(found, token_file.read_text().strip()), found.rootfs)
    write_private(C.HOME / STATE, json.dumps({
        "config": str(found.config_dir / "config.toml"),
        "rootfs": str(found.rootfs) if found.rootfs else None,
        "start_cmd": found.start_cmd(JARVIS_PORT) or ""}))
    for n in notes:
        print("  NOTE: " + n)
    if not cfg["watchdog"]["start_cmd"]:
        print("  NOTE: I don't know how to start this OpenJarvis, so it won't be restarted for you. "
              "To change that, set watchdog.start_cmd with: jarvisctl config")


def uninstall(args):
    p = C.HOME / STATE
    if p.exists():
        s = json.loads(p.read_text())
        register.unregister(s["config"], s["rootfs"])
        p.unlink()


def main():
    ap = argparse.ArgumentParser(prog="install.sh")
    ap.add_argument("step", choices=["check", "install", "uninstall"])
    ap.add_argument("--distro", help='proot-distro name, or "termux"')
    ap.add_argument("--openjarvis-dir", help="folder that holds OpenJarvis's config.toml")
    args = ap.parse_args()
    try:
        {"check": check, "install": install, "uninstall": uninstall}[args.step](args)
    except register.RegisterError as e:
        sys.exit(f"Left OpenJarvis's settings alone: {e}.\n"
                 f"Edit the [tools.mcp] section by hand (see README), then run this again.")
    except (detect.NotFound, OSError) as e:
        sys.exit(str(e))
    except ValueError as e:
        sys.exit(f"{C.HOME}/config.json is not valid: {e}. Fix or delete it, then run this again.")


if __name__ == "__main__":
    main()
