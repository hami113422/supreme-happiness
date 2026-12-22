"""Call the root tool server from Termux."""
import json
import urllib.request

from . import config as C, ports


class ToolError(RuntimeError):
    pass


def call(tool, **args):
    """Text a tool returned. Checks who is on the port before sending the token."""
    port = int(C.load()["mcp"]["port"])
    token = (C.HOME / "mcp-token").read_text().strip()
    state = ports.state(port, token)
    if state != "ours":
        raise ToolError(f"another app is using port {port}" if state == "other"
                        else "the root tool server is not running")
    body = {"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": tool, "arguments": args}}
    req = urllib.request.Request(f"http://127.0.0.1:{port}/mcp", json.dumps(body).encode(),
                                 {"Authorization": f"Bearer {token}", "Content-Type": "application/json"})
    # Never send this through a proxy, whatever the environment says.
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with opener.open(req, timeout=60) as r:
        res = json.load(r)["result"]
    text = res["content"][0]["text"]
    if res["isError"]:
        raise ToolError(text)
    return text


def notify(title, text):
    call("notify", title=title, text=text)
