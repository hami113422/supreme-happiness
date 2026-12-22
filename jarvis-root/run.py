"""Starts the root side. Called by the `run` script next to the installed copy."""
import importlib
import os
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parents[1]
sys.path[:] = [p for p in sys.path if p.startswith(f"{BASE}/")]
sys.path.insert(0, str(BASE / "app"))

from jarvis_root import config, events, mcp_server, ports, rootsetup, sentinel  # noqa: E402


def check_private():
    """Stop if any loaded code came from Termux, where other programs could have changed it."""
    with open("/proc/self/maps") as fh:
        for line in fh:
            if f"{config.TERMUX_FILES}/" in line or "/com.termux/" in line:
                sys.exit(f"Refusing to run as root with a file from Termux loaded: {line.split()[-1]}")


def verify():
    """Load every compiled module, so a library missing from the copy shows up now."""
    import _socket
    folder = Path(getattr(_socket, "__file__", None) or BASE / "x").parent  # no file when built in
    if not folder.is_relative_to(BASE):
        sys.exit(f"Python loads its modules from {folder}, not from the private copy")
    for f in sorted(folder.glob("*.so")):
        try:
            importlib.import_module(f.name.split(".")[0])
        except ImportError as e:
            print(f"  (module {f.name} is not usable: {e})")
    check_private()


def status():
    state = ports.state(int(config.load()["mcp"]["port"]), (config.HOME / "mcp-token").read_text().strip())
    print({"ours": "root tools: running", "free": "root tools: not running",
           "other": "root tools: off, because another app is using the port"}[state])
    sys.exit(state != "ours")


def show_events():
    for e in events.recent(30):
        print(e["ts"][:19], e["kind"], e["msg"])


if __name__ == "__main__":
    check_private()
    if os.geteuid() != 0:
        sys.exit("This part must run as root")
    os.umask(0o077)
    command = sys.argv[1]
    if command == "setup":
        rootsetup.main(sys.argv[2])
    else:
        {"server": mcp_server.main, "sentinel": sentinel.main, "status": status,
         "events": show_events, "verify": verify}[command]()
