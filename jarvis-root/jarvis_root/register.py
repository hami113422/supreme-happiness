"""Add our tool server to OpenJarvis's config.toml, or take it out again.

OpenJarvis reads `servers` under [tools.mcp] as a string holding either JSON or the
path of a JSON file:
https://open-jarvis.github.io/OpenJarvis/user-guide/mcp-external-servers/

Edits touch only the `servers` line, so comments and layout survive. Before saving,
the new text is parsed and compared with the old. If anything else would change, or
the file has a shape we don't handle, nothing is written.
"""
import copy
import json
import os
import re
import shutil
import tomllib
from pathlib import Path

NAME = "jarvis-root"
OWN_FILE = "jarvis-root-mcp.json"
MARK = "# added by jarvis-root"  # on a section header we wrote, so uninstall can remove it
_HEADER = re.compile(r"\s*\[\s*tools\s*\.\s*mcp\s*\]\s*(#.*)?$")
_TABLE = re.compile(r"\s*\[")
_SERVERS = re.compile(r"""(\s*servers\s*=\s*)("(?:[^"\\]|\\.)*"|'[^']*')(\s*(?:#.*)?)$""")


class RegisterError(RuntimeError):
    pass


def _toml_string(s):
    # A JSON string is also a TOML basic string, except that TOML wants DEL escaped.
    return json.dumps(s, ensure_ascii=False).replace("\x7f", "\\u007f")


def _write(path, text, mode=None):
    path = Path(os.path.realpath(path))
    if mode is None:
        mode = path.stat().st_mode & 0o777 if path.exists() else 0o600
    tmp = path.with_name(path.name + ".jarvis-root.tmp")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        fh.write(text)
    os.chmod(tmp, mode)
    os.replace(tmp, path)


class _Config:
    def __init__(self, path, rootfs):
        self.path, self.rootfs = Path(path), rootfs and Path(rootfs)
        self.exists = self.path.exists()
        self.backup = self.path.with_name(self.path.name + ".before-jarvis-root")
        try:
            self.text = self.path.read_text(encoding="utf-8") if self.exists else ""
            self.data = tomllib.loads(self.text)
        except (OSError, ValueError) as e:
            raise RegisterError(f"cannot read {self.path}: {e}") from e
        tools = self.data.get("tools", {})
        self.mcp = tools.get("mcp", {}) if isinstance(tools, dict) else None
        if not isinstance(self.mcp, dict):
            raise RegisterError("[tools.mcp] is not a normal section")
        raw = self.mcp.get("servers", "")
        if not isinstance(raw, str):
            raise RegisterError("servers is not a string, which OpenJarvis cannot read either")
        self.raw = raw.strip()
        self.file = None
        if not self.raw:
            self.servers = []
        elif self.raw[0] in "[{":
            self.servers = self._parse(self.raw)
        else:
            self.file = self._locate(self.raw)
            try:
                self.servers = self._parse(self.file.read_text(encoding="utf-8"))
            except OSError as e:
                raise RegisterError(f"cannot read the servers file {self.file}: {e}") from e

    def _locate(self, value):
        """The real path of a servers file, which may be written as the distro sees it."""
        base = self.path.parent
        if value.startswith("~/"):
            home = base.parent if base.name == ".openjarvis" else Path.home()
            return home / value[2:]
        if value.startswith("/") and self.rootfs and not value.startswith(("/data/", "/sdcard/", "/storage/")):
            return self.rootfs / value[1:]
        return base / value

    @staticmethod
    def _parse(text):
        try:
            v = json.loads(text)
            v = v if isinstance(v, list) else [v]
            v = [json.loads(s) if isinstance(s, str) else s for s in v]
        except ValueError as e:
            raise RegisterError(f"the servers list is not valid JSON: {e}") from e
        if not all(isinstance(s, dict) for s in v):
            raise RegisterError("the servers list holds something that is not a server")
        return v

    def with_servers(self, value):
        """config.toml text with `servers` set to value, or removed when value is None."""
        lines = self.text.splitlines(keepends=True)
        head = next((i for i, l in enumerate(lines) if _HEADER.match(l.rstrip("\r\n"))), None)
        want = copy.deepcopy(self.data)
        mcp = want.setdefault("tools", {}).setdefault("mcp", {})
        mcp.pop("servers", None)
        if value is not None:
            mcp["servers"] = value
        if head is None:
            gap = "" if not self.text else "\n" if self.text.endswith("\n") else "\n\n"
            mcp.setdefault("enabled", True)
            new = f"{self.text}{gap}[tools.mcp]  {MARK}\nenabled = true\nservers = {_toml_string(value)}\n"
        else:
            end = next((i for i in range(head + 1, len(lines)) if _TABLE.match(lines[i])), len(lines))
            at = next((i for i in range(head + 1, end) if _SERVERS.match(lines[i].rstrip("\r\n"))), None)
            if at is not None:
                body = lines[at].rstrip("\r\n")
                m, eol = _SERVERS.match(body), lines[at][len(body):]
                lines[at] = "" if value is None else m[1] + _toml_string(value) + m[3] + eol
            elif value is not None:
                if not lines[head].endswith("\n"):
                    lines[head] += "\n"
                lines.insert(head + 1, f"servers = {_toml_string(value)}\n")
            if value is None and MARK in lines[head] and mcp == {"enabled": True}:
                section = [l.strip() for l in lines[head + 1:end] if l.strip()]
                if section == ["enabled = true"]:
                    del lines[head:end]
                    if head and not lines[head - 1].strip():
                        del lines[head - 1]
                    del want["tools"]["mcp"]
                    if not want["tools"] and "tools" not in tomllib.loads("".join(lines)):
                        del want["tools"]
            new = "".join(lines)
        try:
            ok = tomllib.loads(new) == want
        except ValueError:
            ok = False
        if not ok:
            raise RegisterError("config.toml is laid out in a way this installer cannot edit safely")
        return new

    def save(self, text, mode=None):
        if text == self.text:
            return
        if self.exists and not self.backup.exists() and MARK not in self.text:
            shutil.copy2(self.path, self.backup)
        _write(self.path, text, mode)


def _json(servers):
    return json.dumps(servers, indent=2, ensure_ascii=False) + "\n"


def register(config, entry, rootfs=None, dry_run=False):
    """Add or update our server. Returns notes about settings that would hide the tools."""
    c = _Config(config, rootfs)
    servers = [s for s in c.servers if s.get("name") != entry["name"]] + [entry]
    if c.file:
        changed, target, text = servers != c.servers, c.file, c.text
    elif c.raw:
        changed, target = False, None
        text = c.with_servers(json.dumps(servers, ensure_ascii=False)) if servers != c.servers else c.text
    else:
        changed, target, text = True, c.path.parent / OWN_FILE, c.with_servers(OWN_FILE)
    if not dry_run:
        if changed:
            _write(target, _json(servers), 0o600)
        c.save(text, 0o600 if entry.get("token") and target is None else None)
    return _notes(c.data)


def unregister(config, rootfs=None, name=NAME):
    """Remove our server and leave every other one alone."""
    if not Path(config).exists():
        return
    c = _Config(config, rootfs)
    rest = [s for s in c.servers if s.get("name") != name]
    ours = c.file is not None and c.file.name == OWN_FILE
    if rest == c.servers and not (ours and not rest):
        return
    if c.file and not (ours and not rest):
        _write(c.file, _json(rest))
    else:
        c.save(c.with_servers(json.dumps(rest, ensure_ascii=False) if rest else None))
        if ours:
            c.file.unlink(missing_ok=True)
        if not c.path.read_text().strip() and not c.backup.exists():
            c.path.unlink()  # we created this file


def _notes(data):
    tools, agent = data.get("tools", {}), data.get("agent", {})
    notes = []
    if tools.get("mcp", {}).get("enabled") is False:
        notes.append("[tools.mcp] has enabled = false, so OpenJarvis loads no outside tools. "
                     "I left it alone. Set it to true to use the root tools.")
    allowed = tools.get("enabled") or agent.get("tools")
    if allowed:
        notes.append(f"OpenJarvis is limited to these tools: {allowed}. "
                     "Add the root tools you want to that list, or empty it to allow all of them.")
    if agent.get("default_agent", "simple") == "simple":
        notes.append('The default agent is "simple", which cannot use tools. '
                     "Use: jarvis ask --agent orchestrator \"...\"")
    return notes
