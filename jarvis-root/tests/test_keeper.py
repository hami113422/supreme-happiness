"""The Termux-side keeper that restarts OpenJarvis and the HTTP tool server."""
import copy, os, tempfile, unittest
from unittest import mock

os.environ.setdefault("JARVIS_ROOT_HOME", tempfile.mkdtemp())
from jarvis_root import config as C, keeper


class Keep(unittest.TestCase):
    def setUp(self):
        C.HOME.mkdir(parents=True, exist_ok=True)
        (C.HOME / "DISABLED").unlink(missing_ok=True)
        self.t, self.procs, self.started = 1e6, [], []
        self.cfg = copy.deepcopy(C.DEFAULTS)
        self.cfg["watchdog"]["start_cmd"] = "jarvis serve"
        p = mock.patch.object(C, "load", side_effect=lambda: self.cfg); p.start(); self.addCleanup(p.stop)
        p = mock.patch.object(keeper.caps, "notify"); self.notify = p.start(); self.addCleanup(p.stop)
        self.k = keeper.Keeper(now=lambda: self.t, spawn=lambda cmd, log: self.started.append(cmd),
                               processes=lambda: self.procs, port_state=lambda port, token: self.port)
        self.port = "ours"
        (C.HOME / "mcp-token").write_text("tok")

    def ticks(self, seconds, step=15):
        for _ in range(0, seconds, step):
            self.k.tick(); self.t += step

    def test_restarts_openjarvis_when_down(self):
        self.k.tick()
        self.assertEqual(self.started, ["jarvis serve"])
        self.notify.assert_called_once()

    def test_leaves_running_openjarvis_alone(self):
        self.procs = ["python3 /x/jarvis serve --port 8000"]
        self.k.tick()
        self.assertEqual(self.started, [])

    def test_backs_off_when_it_keeps_crashing(self):
        self.ticks(3600)
        self.assertLessEqual(len(self.started), 7)
        self.assertGreaterEqual(len(self.started), 4)

    def test_paused(self):
        (C.HOME / "DISABLED").touch()
        self.addCleanup((C.HOME / "DISABLED").unlink)
        self.k.tick()
        self.assertEqual(self.started, [])

    def test_no_start_command_means_no_restart(self):
        self.cfg["watchdog"]["start_cmd"] = ""
        self.k.tick()
        self.assertEqual(self.started, [])

    def test_http_tool_server_comes_up_before_openjarvis(self):
        # OpenJarvis only looks for tools once, when it starts.
        self.cfg["mcp"]["transport"] = "http"
        self.port = "free"
        self.k.tick()
        self.assertEqual(len(self.started), 1)
        self.assertIn("jarvis_root.mcp_server", str(self.started[0]))
        self.port = "ours"
        self.k.tick()
        self.assertEqual(self.started[1], "jarvis serve")

    def test_another_app_on_the_port_stops_openjarvis_being_started(self):
        # OpenJarvis would send the root token to whatever answers there.
        self.cfg["mcp"]["transport"] = "http"
        self.port = "other"
        self.ticks(600)
        self.assertEqual(self.started, [])
        self.notify.assert_called_once()

    def test_writes_heartbeat(self):
        self.k.tick()
        self.assertTrue((C.HOME / "keeper.heartbeat").exists())


if __name__ == "__main__":
    unittest.main()
