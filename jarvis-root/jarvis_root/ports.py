"""Who is on the other end of a local connection, in both directions.

Any app can listen on 127.0.0.1, and OpenJarvis sends the token to whatever answers.
So we ask the server to prove it knows the token, without sending the token itself.
"""
import hashlib
import hmac
import http.client
import secrets
import socket


def find_uid(table, client_port, server_port):
    """The app id that owns the client end, from the text of /proc/net/tcp or tcp6."""
    for line in table.splitlines():
        f = line.split()
        if len(f) > 7 and f[3] == "01" and f[7].isdigit():  # 01 = connected
            if [int(a.rsplit(":", 1)[1], 16) for a in f[1:3]] == [client_port, server_port]:
                return int(f[7])
    return None


def peer_uid(client_port, server_port):
    for name in ("/proc/net/tcp", "/proc/net/tcp6"):
        try:
            with open(name) as fh:
                uid = find_uid(fh.read(), client_port, server_port)
        except OSError:
            continue
        if uid is not None:
            return uid
    return None


def proof(token, nonce):
    return hmac.new(token.encode(), b"jarvis-root:" + nonce.encode(), hashlib.sha256).hexdigest()


def state(port, token):
    """"free", "ours", or "other" when a different program has the port."""
    try:
        socket.create_connection(("127.0.0.1", port), timeout=2).close()
    except ConnectionRefusedError:
        try:
            socket.create_server(("127.0.0.1", port)).close()
            return "free"
        except OSError:
            return "other"
    except OSError:
        return "other"
    nonce = secrets.token_hex(16)
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=3)
    try:
        conn.request("GET", f"/whoami/{nonce}")
        answer = conn.getresponse().read(200)
    except (OSError, http.client.HTTPException):
        return "other"
    finally:
        conn.close()
    return "ours" if hmac.compare_digest(answer, proof(token, nonce).encode()) else "other"
