"""MCP server that gives OpenJarvis the root tools. Standard library only.

Runs as root, started at boot. OpenJarvis connects to it over HTTP, through its
[tools.mcp] settings. Three things keep other apps out: it listens only on
127.0.0.1, it hangs up on callers that aren't Termux or root, and it needs a token.
"""
import hmac
import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from . import __version__, caps, config, events, ports


def as_bool(v):
    """Small models often send "false" as text, which Python would treat as true."""
    if isinstance(v, str):
        if v.strip().lower() in ("true", "1", "yes", "on"):
            return True
        if v.strip().lower() in ("false", "0", "no", "off"):
            return False
        raise ValueError(f"expected true or false, got {v!r}")
    return bool(v)


S = lambda **props: {"type": "object", "properties": props}
STR = lambda d: {"type": "string", "description": d}
INT = lambda d: {"type": "integer", "description": d}
BOOL = lambda d: {"type": "boolean", "description": d}

# name -> (description, input schema, required, handler)
TOOLS = {
    "system_status": ("Battery, temperatures, RAM, storage, CPU load and uptime of the phone.",
                      S(), [], lambda a: caps.system_status()),
    "top_processes": ("Top processes by CPU usage.", S(n=INT("how many, default 10")), [],
                      lambda a: caps.top_processes(int(a.get("n", 10)))),
    "kill_process": ("Kill a process by PID (system-critical processes are refused).",
                     S(pid=INT("process id")), ["pid"], lambda a: caps.kill_process(a["pid"])),
    "list_apps": ("List installed packages.", S(third_party_only=BOOL("default true")), [],
                  lambda a: caps.list_packages(as_bool(a.get("third_party_only", True)))),
    "app_control": ("Control an app: force_stop, freeze, unfreeze, launch, clear_cache, info.",
                    S(action=STR("force_stop|freeze|unfreeze|launch|clear_cache|info"),
                      package=STR("e.g. com.spotify.music")), ["action", "package"],
                    lambda a: caps.app_action(a["action"], a["package"])),
    "app_permission": ("Grant or revoke a runtime permission for an app.",
                       S(package=STR("package"), permission=STR("e.g. android.permission.CAMERA"),
                         grant=BOOL("true=grant false=revoke")), ["package", "permission"],
                       lambda a: caps.grant_permission(a["package"], a["permission"], as_bool(a.get("grant", True)))),
    "toggle": ("Switch a radio/mode: wifi, bluetooth, mobile_data, airplane, battery_saver, location, dnd, stay_awake.",
               S(name=STR("toggle name"), on=BOOL("true to enable")), ["name", "on"],
               lambda a: caps.set_toggle(a["name"], as_bool(a["on"]))),
    "brightness": ("Set screen brightness 1-255.", S(level=INT("1-255")), ["level"],
                   lambda a: caps.set_brightness(a["level"])),
    "cpu_governor": ("Read or set CPU governor (e.g. powersave, schedutil, performance).",
                     S(governor=STR("leave empty to just read")), [],
                     lambda a: caps.cpu_governor(a.get("governor", ""))),
    "free_memory": ("Drop kernel page cache to free RAM.", S(), [], lambda a: caps.drop_caches()),
    "free_storage": ("Trim all app caches to free storage.", S(), [], lambda a: caps.trim_storage()),
    "power": ("lock, wake, reboot or shutdown the phone.", S(action=STR("lock|wake|reboot|shutdown")),
              ["action"], lambda a: caps.power(a["action"])),
    "network_status": ("Interfaces, Wi-Fi, route and DNS.", S(), [], lambda a: caps.network_status()),
    "listening_ports": ("Open listening TCP ports and the app that owns each.", S(), [],
                        lambda a: caps.listening_ports()),
    "security_audit": ("Security posture: SELinux, ADB, sideload-capable apps, accessibility services, "
                       "device admins, exposed ports, patch level.", S(), [], lambda a: caps.security_audit()),
    "screenshot": ("Capture the screen to a PNG and return its path.", S(path=STR("optional path")), [],
                   lambda a: caps.screenshot(a.get("path", ""))),
    "logcat": ("Recent warning/error system log lines, optionally filtered.",
               S(filter=STR("text filter"), lines=INT("10-1000")), [],
               lambda a: caps.logcat(a.get("filter", ""), a.get("lines", 100))),
    "backup_now": ("Back up OpenJarvis data to private root-only storage (keeps the newest few).", S(), [],
                   lambda a: caps.backup_now()),
    "notify": ("Post a phone notification.", S(title=STR("title"), text=STR("body")), ["title", "text"],
               lambda a: caps.notify(a["title"], a["text"])),
    "speak": ("Speak text aloud (needs Termux:API).", S(text=STR("text")), ["text"],
              lambda a: caps.speak(a["text"])),
    "sentinel_events": ("What the autonomous sentinel has detected and done recently.",
                        S(limit=INT("default 30")), [], lambda a: events.recent(int(a.get("limit", 30)))),
    "root_shell": ("Run a root shell command (disabled unless enabled in config; destructive patterns refused).",
                   S(cmd=STR("shell command"), timeout=INT("seconds, max 120")), ["cmd"],
                   lambda a: caps.root_shell(a["cmd"], a.get("timeout", 30))),
}


def tool_list():
    out = []
    for name, (desc, schema, req, _) in TOOLS.items():
        sc = dict(schema)
        if req:
            sc["required"] = req
        out.append({"name": name, "description": desc, "inputSchema": sc})
    return out


def call_tool(name, args):
    if name not in TOOLS:
        return {"content": [{"type": "text", "text": f"unknown tool {name}"}], "isError": True}
    try:
        res = TOOLS[name][3](args or {})
        text = res if isinstance(res, str) else json.dumps(res, indent=1, default=str)
        events.log("tool", name, args=args)
        return {"content": [{"type": "text", "text": text}], "isError": False}
    except Exception as e:
        events.log("tool_error", f"{name}: {type(e).__name__}: {e}", args=args)
        return {"content": [{"type": "text", "text": f"{type(e).__name__}: {e}"}], "isError": True}


def handle(msg):
    mid, method, params = msg.get("id"), msg.get("method"), msg.get("params") or {}
    if method == "initialize":
        result = {"protocolVersion": params.get("protocolVersion", "2025-06-18"),
                  "capabilities": {"tools": {"listChanged": False}},
                  "serverInfo": {"name": "jarvis-root", "version": __version__}}
    elif method == "tools/list":
        result = {"tools": tool_list()}
    elif method == "tools/call":
        result = call_tool(params.get("name"), params.get("arguments"))
    elif method == "ping":
        result = {}
    elif mid is None:  # notification (e.g. notifications/initialized)
        return None
    else:
        return {"jsonrpc": "2.0", "id": mid, "error": {"code": -32601, "message": f"method not found: {method}"}}
    return {"jsonrpc": "2.0", "id": mid, "result": result}


def handle_text(text):
    """One JSON-RPC message in, one reply out, or None for a notification."""
    try:
        msg = json.loads(text)
        if not isinstance(msg, dict):
            raise ValueError("expected a JSON object")
    except ValueError as e:
        return {"jsonrpc": "2.0", "id": None, "error": {"code": -32700, "message": f"parse error: {e}"}}
    try:
        return handle(msg)
    except Exception as e:
        return {"jsonrpc": "2.0", "id": msg.get("id"),
                "error": {"code": -32603, "message": f"{type(e).__name__}: {e}"}}


def make_http_server(token, port, allowed_uids):
    if not token:
        raise ValueError("refusing to serve root tools without a token")
    expected = f"Bearer {token}".encode()

    class Handler(BaseHTTPRequestHandler):
        timeout = 30

        def reply(self, code, body=b""):
            self.send_response(code)
            if body:
                self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            nonce = self.path.removeprefix("/whoami/")
            if nonce == self.path or len(nonce) > 64:
                return self.reply(404)
            self.reply(200, ports.proof(token, nonce).encode())

        def do_POST(self):
            given = self.headers.get("Authorization", "").encode("utf-8", "replace")
            if not hmac.compare_digest(given, expected):
                self.close_connection = True
                return self.reply(401)
            size = self.headers.get("Content-Length", "")
            if not size.isdigit() or int(size) > 1_000_000:
                self.close_connection = True
                return self.reply(413)
            res = handle_text(self.rfile.read(int(size)).decode("utf-8", "replace"))
            if res is None:
                return self.reply(202)
            self.reply(200, json.dumps(res).encode())

        def log_message(self, *args):
            pass

    class Server(ThreadingHTTPServer):
        daemon_threads = True

        def verify_request(self, request, client_address):
            # Runs before any of the request is read.
            return ports.peer_uid(client_address[1], self.server_port) in self.allowed_uids

        def handle_error(self, request, client_address):
            pass  # a caller that hangs up early is not worth a stack trace

    server = Server(("127.0.0.1", port), Handler)
    server.allowed_uids = set(allowed_uids)
    return server


def main():
    uid = caps.termux_uid()
    if not uid and uid != 0:
        sys.exit("Termux is not available yet")
    token = (config.HOME / "mcp-token").read_text().strip()
    make_http_server(token, int(config.load()["mcp"]["port"]), {0, uid}).serve_forever()
