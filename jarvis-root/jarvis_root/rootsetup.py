"""The root half of installing. Reads three values from Termux and trusts none of them."""
import json
import os
import re

from . import config as C


def read_handover(path):
    # Root is reading a file Termux can change, so don't follow links out of there.
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd) as fh:
        d = json.loads(fh.read(10_000))
    token, port, backup = d["token"], d["port"], d["backup"]
    if not (isinstance(token, str) and re.fullmatch(r"[A-Za-z0-9_-]{32,100}", token)):
        raise ValueError("bad token")
    if type(port) is not int or not 1024 <= port <= 65535:
        raise ValueError("bad port")
    if backup != "" and not (isinstance(backup, str) and backup.startswith(f"{C.TERMUX_FILES}/")
                             and ".." not in backup.split("/") and backup.isprintable()):
        raise ValueError("bad backup folder")
    return token, port, backup


def write(path, text):
    tmp = path.with_suffix(".tmp")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as fh:
        fh.write(text)
    os.replace(tmp, path)


def main(path):
    token, port, backup = read_handover(path)
    C.HOME.mkdir(parents=True, exist_ok=True, mode=0o700)
    p = C.HOME / "config.json"
    cfg = json.loads(p.read_text()) if p.exists() else {}
    cfg.setdefault("mcp", {})["port"] = port
    cfg.setdefault("backup", {})["paths"] = [backup] if backup else []
    write(p, json.dumps(cfg, indent=2) + "\n")
    write(C.HOME / "mcp-token", token)
