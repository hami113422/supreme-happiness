"""The Termux half of installing: OpenJarvis's settings, the token, and a copy of Python for root."""
import argparse
import json
import os
import secrets
import sys
from pathlib import Path

from . import bundle, config as C, detect, ports, register

JARVIS_PORT = 8000
STATE = "install.json"


def write_private(path, text):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as fh:
        fh.write(text)
    os.chmod(path, 0o600)


def locate(args):
    found = detect.choose(detect.find(Path.home(), os.environ["PREFIX"]), args.distro, args.openjarvis_dir)
    if str(found.config_dir.resolve()).startswith(("/sdcard", "/storage", "/mnt")):
        raise OSError(f"{found.config_dir} is on shared storage, where other apps could read the token")
    return found


def user_settings():
    p = C.HOME / "config.json"
    if not p.exists():
        return {}
    cfg = json.loads(p.read_text())
    if not isinstance(cfg, dict):
        raise ValueError("expected a JSON object")
    return cfg


def pick_port(wanted, token):
    """The wanted port, or the next one no other app is using."""
    for port in [wanted, *range(8766, 8800)]:
        if ports.state(port, token) != "other":
            return port
    raise OSError("Every port from 8766 to 8799 is in use by another app")


def server_entry(token, port):
    return {"name": register.NAME, "url": f"http://127.0.0.1:{port}/mcp", "token": token}


def check(args):
    """Everything that can go wrong, tried before the installer changes anything."""
    found = locate(args)
    user_settings()
    register.register(found.config_dir / "config.toml", server_entry("x", 0), found.rootfs, dry_run=True)
    print(f"  OpenJarvis: {found.label}, settings in {found.config_dir}")


def install(args):
    found = locate(args)
    C.HOME.mkdir(parents=True, exist_ok=True)
    token_file = C.HOME / "mcp-token"

    # Only what depends on this phone goes in config.json. Everything else stays a
    # default, so later versions can improve it.
    cfg = user_settings()
    mcp = cfg.setdefault("mcp", {})
    mcp.pop("transport", None)  # used by an earlier version
    cfg.pop("backup", None)
    wanted = int(mcp.get("port", C.DEFAULTS["mcp"]["port"]))
    token = token_file.read_text().strip() if token_file.exists() else ""
    port = mcp["port"] = pick_port(wanted, token)
    if port != wanted:
        print(f"  NOTE: another app is using port {wanted}, so I chose {port}.")
        token = ""  # OpenJarvis may have sent the old one to that app
    if not token:
        token = secrets.token_urlsafe(32)
        write_private(token_file, token)
    cfg.setdefault("watchdog", {}).setdefault("start_cmd", "")
    old = json.loads((C.HOME / STATE).read_text()) if (C.HOME / STATE).exists() else {}
    if cfg["watchdog"]["start_cmd"] in ("", old.get("start_cmd")):  # keep a command the user wrote
        cfg["watchdog"]["start_cmd"] = found.start_cmd(JARVIS_PORT) or ""
    write_private(C.HOME / "config.json", json.dumps(cfg, indent=2) + "\n")

    if old and old["config"] != str(found.config_dir / "config.toml"):
        register.unregister(old["config"], old["rootfs"])  # OpenJarvis moved
    notes = register.register(found.config_dir / "config.toml",
                              server_entry(token, port), found.rootfs)
    write_private(C.HOME / STATE, json.dumps({
        "config": str(found.config_dir / "config.toml"),
        "rootfs": str(found.rootfs) if found.rootfs else None,
        "start_cmd": found.start_cmd(JARVIS_PORT) or ""}))
    bundle.build(C.HOME / "python")
    bundle.check(C.HOME / "python", Path(__file__).resolve().parents[1] / "run.py")
    inside = str(found.config_dir).startswith(str(C.TERMUX_FILES) + "/")
    write_private(C.HOME / "for-root.json", json.dumps({
        "token": token, "port": port, "backup": str(found.config_dir) if inside else ""}))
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
