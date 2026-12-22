"""The HTTP transport used when OpenJarvis runs inside a Linux environment."""
import json, os, socket, threading, unittest, urllib.error, urllib.request

from unittest import mock

from jarvis_root import mcp_server, ports


class Http(unittest.TestCase):
    def setUp(self):
        self.srv = mcp_server.make_http_server("tok", 0, {os.getuid()})
        threading.Thread(target=self.srv.serve_forever, daemon=True).start()
        self.addCleanup(self.srv.server_close)
        self.addCleanup(self.srv.shutdown)

    def post(self, body, token="tok"):
        h = {"Content-Type": "application/json"}
        if token is not None:
            h["Authorization"] = f"Bearer {token}"
        url = f"http://127.0.0.1:{self.srv.server_port}/mcp"
        try:
            with urllib.request.urlopen(urllib.request.Request(url, body, h), timeout=5) as r:
                return r.status, r.read()
        except urllib.error.HTTPError as e:
            return e.code, e.read()

    def rpc(self, method, id_=1, **k):
        m = {"jsonrpc": "2.0", "method": method}
        if id_:
            m["id"] = id_
        return self.post(json.dumps(m).encode(), **k)

    def test_lists_all_22_tools(self):
        code, body = self.rpc("tools/list")
        self.assertEqual((code, len(json.loads(body)["result"]["tools"])), (200, 22))

    def test_wrong_or_missing_token_is_refused(self):
        self.assertEqual(self.rpc("tools/list", token="nope")[0], 401)
        self.assertEqual(self.rpc("tools/list", token=None)[0], 401)

    def test_notification_gets_202_and_no_body(self):
        self.assertEqual(self.rpc("notifications/initialized", id_=None), (202, b""))

    def test_bad_json_is_a_parse_error(self):
        self.assertEqual(json.loads(self.post(b"{oops")[1])["error"]["code"], -32700)

    def test_only_listens_on_this_phone(self):
        self.assertEqual(self.srv.server_address[0], "127.0.0.1")

    def test_other_apps_are_cut_off_even_with_the_token(self):
        self.srv.allowed_uids = {os.getuid() + 1}
        with self.assertRaises(OSError):
            self.rpc("tools/list")
        self.assertEqual(ports.state(self.srv.server_port, "tok"), "other")

    def test_caller_that_cannot_be_identified_is_cut_off(self):
        with mock.patch.object(ports, "peer_uid", return_value=None), self.assertRaises(OSError):
            self.rpc("tools/list")

    def test_finds_the_caller_among_other_connections(self):
        mapped = "0000000000000000FFFF0000"
        table = ("  sl  local_address rem_address st\n"
                 " 0: 0100007F:2257 0100007F:9C40 01 0:0 00:0 0 0\n"         # our own end
                 " 1: 0100007F:9C40 0100007F:0050 01 0:0 00:0 0 10111\n"     # same port, other server
                 f" 2: {mapped}0100007F:9C40 {mapped}0100007F:2257 01 0:0 00:0 0 10200\n")
        self.assertEqual(ports.find_uid(table, 0x9C40, 0x2257), 10200)
        self.assertIsNone(ports.find_uid(table, 0x9C41, 0x2257))

    def test_can_prove_it_is_ours_without_being_sent_the_token(self):
        port = self.srv.server_port
        self.assertEqual(ports.state(port, "tok"), "ours")
        self.assertEqual(ports.state(port, "different"), "other")

    def test_another_app_on_the_port_is_recognised_and_never_sees_the_token(self):
        seen = []
        with socket.create_server(("127.0.0.1", 0)) as s:
            def app():
                c, _ = s.accept(); c.close()      # the plain "is anyone there" connection
                c, _ = s.accept()
                seen.append(c.recv(4096)); c.sendall(b"HTTP/1.0 200 OK\r\n\r\nhello"); c.close()
            t = threading.Thread(target=app, daemon=True); t.start()
            self.assertEqual(ports.state(s.getsockname()[1], "sekrit-token"), "other")
            t.join(5)
        self.assertTrue(seen and seen[0].startswith(b"GET "))
        self.assertNotIn(b"sekrit-token", seen[0])

    def test_free_port(self):
        with socket.create_server(("127.0.0.1", 0)) as s:
            port = s.getsockname()[1]
        self.assertEqual(ports.state(port, "tok"), "free")

    def test_empty_token_is_never_accepted(self):
        with self.assertRaises(ValueError):
            mcp_server.make_http_server("", 0, {0})


if __name__ == "__main__":
    unittest.main()
