"""The HTTP transport used when OpenJarvis runs inside a Linux environment."""
import json, threading, unittest, urllib.error, urllib.request

from jarvis_root import mcp_server


class Http(unittest.TestCase):
    def setUp(self):
        self.srv = mcp_server.make_http_server("tok", port=0)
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

    def test_empty_token_is_never_accepted(self):
        with self.assertRaises(ValueError):
            mcp_server.make_http_server("", port=0)


if __name__ == "__main__":
    unittest.main()
