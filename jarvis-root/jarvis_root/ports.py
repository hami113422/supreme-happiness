"""Tell our tool server apart from another app on the same port.

Any app can listen on 127.0.0.1, and OpenJarvis sends the token to whatever answers.
So we ask the server to prove it knows the token, without sending the token itself.
"""
import hashlib
import hmac
import http.client
import secrets
import socket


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
