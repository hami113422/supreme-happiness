"""Event log and the sentinel's saved state.

The sentinel runs as root and the tool server runs as Termux. Android's SELinux
rules stop Termux from writing to a file that root created, so each side writes
its own log file and readers merge them.
"""
import json
from datetime import datetime

from . import config as C

WRITER = "tools"  # the sentinel and the keeper set their own name at startup


def _f(name):
    C.HOME.mkdir(parents=True, exist_ok=True)
    return C.HOME / name


def log(kind, msg, **data):
    rec = {"ts": datetime.now().isoformat(timespec="microseconds"), "kind": kind, "msg": msg, **data}
    try:
        p = _f(f"events-{WRITER}.jsonl")
        with open(p, "a") as fh:
            fh.write(json.dumps(rec, default=str) + "\n")
        if p.stat().st_size > 2_000_000:  # rotate at about 2 MB
            lines = p.read_text().splitlines()[-5000:]
            p.write_text("\n".join(lines) + "\n")
    except OSError:
        pass  # logging must never break a tool call
    return rec


def recent(limit=30):
    out = []
    for p in _f("").glob("events-*.jsonl"):
        try:
            lines = p.read_text().splitlines()
        except OSError:
            continue
        for line in lines[-max(1, limit):]:
            try:
                rec = json.loads(line)
                rec["ts"]
            except (ValueError, KeyError, TypeError):
                continue
            out.append(rec)
    return sorted(out, key=lambda r: r["ts"])[-max(1, limit):]


def load_state():
    try:
        s = json.loads(_f("state.json").read_text())
        return s if isinstance(s, dict) else {}
    except (OSError, ValueError):
        return {}


def save_state(s):
    p = _f("state.json")
    tmp = p.with_suffix(".tmp")
    tmp.write_text(json.dumps(s, indent=1, default=str))
    tmp.replace(p)
