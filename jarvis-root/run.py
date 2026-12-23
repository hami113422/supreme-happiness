"""Starts the root side. Called by the `run` script next to the installed copy."""
import importlib
import os
import sys
from pathlib import Path

PYTHON = Path(sys.executable).resolve().parents[1]  # the private copy
APP = Path(__file__).resolve().parent
sys.path[:] = [p for p in sys.path if p.startswith(f"{PYTHON}/")]
sys.path.insert(0, str(APP))

from jarvis_root import config, events, mcp_server, ports, rootsetup, sentinel  # noqa: E402


def check_private(copy_only=False):
    """Stop if any loaded code came from Termux, where other programs could have changed it.

    With copy_only the copy is still in Termux's home folder, so only Termux's
    program folder is off limits.
    """
    off_limits = f"{config.TERMUX_FILES}/" + ("usr/" if copy_only else "")
    with open("/proc/self/maps") as fh:
        files = {line.split(maxsplit=5)[5].strip() for line in fh if len(line.split(maxsplit=5)) == 6}
    files |= {str(getattr(m, "__file__", None) or "") for m in list(sys.modules.values())}
    for f in sorted(files):
        if off_limits in f or (not copy_only and "/com.termux/" in f):
            sys.exit(f"Refusing to run as root with a file from Termux loaded: {f}")


def verify(copy_only=False):
    """Load every compiled module and use the ones that matter, so any problem shows up now."""
    import _socket
    folder = Path(getattr(_socket, "__file__", None) or PYTHON / "x").parent  # no file when built in
    if not folder.is_relative_to(PYTHON):
        sys.exit(f"Python loads its modules from {folder}, not from the private copy")
    for f in sorted(folder.glob("*.so")):
        try:
            importlib.import_module(f.name.split(".")[0])
        except ImportError as e:
            print(f"  (module {f.name} is not usable: {e})")
    ports.proof("token", "nonce")
    check_private(copy_only)


def status():
    state = ports.state(int(config.load()["mcp"]["port"]), (config.HOME / "mcp-token").read_text().strip())
    print({"ours": "root tools: running", "free": "root tools: not running",
           "other": "root tools: off, because another app is using the port"}[state])
    sys.exit(state != "ours")


def show_events():
    for e in events.recent(30):
        print(e["ts"][:19], e["kind"], e["msg"])


if __name__ == "__main__":
    if sys.argv[1:] == ["verify-copy"]:
        verify(copy_only=True)
        sys.exit()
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
