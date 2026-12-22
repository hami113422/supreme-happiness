"""Append-only JSONL event log + small JSON state store, shared by sentinel and MCP server."""
import json, time
from datetime import datetime
from . import config as C

def _f(name):
    C.HOME.mkdir(parents=True, exist_ok=True)
    return C.HOME / name

def log(kind, msg, **data):
    rec = {"ts": datetime.now().isoformat(timespec="seconds"), "kind": kind, "msg": msg, **data}
    try:
        p = _f("events.jsonl")
        with open(p, "a") as fh:
            fh.write(json.dumps(rec, default=str) + "\n")
        if p.stat().st_size > 2_000_000:  # rotate at ~2 MB
            lines = p.read_text().splitlines()[-5000:]
            p.write_text("\n".join(lines) + "\n")
    except OSError:
        pass  # logging must never break a tool call
    return rec

def recent(limit=30, kinds=None):
    p = _f("events.jsonl")
    if not p.exists():
        return []
    out = []
    for line in p.read_text().splitlines()[::-1]:
        try:
            r = json.loads(line)
        except ValueError:
            continue
        if kinds and r["kind"] not in kinds:
            continue
        out.append(r)
        if len(out) >= limit:
            break
    return out[::-1]

def load_state():
    p = _f("state.json")
    try:
        return json.loads(p.read_text())
    except (OSError, ValueError):
        return {}

def save_state(s):
    p = _f("state.json")
    tmp = p.with_suffix(".tmp")
    tmp.write_text(json.dumps(s, indent=1, default=str))
    tmp.replace(p)
