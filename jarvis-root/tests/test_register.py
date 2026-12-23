"""Editing OpenJarvis's config.toml without damaging what is already there."""
import json, stat, tempfile, tomllib, unittest
from pathlib import Path

from jarvis_root import register as R

ENTRY = {"name": "jarvis-root", "command": "/x/jarvis-root-mcp", "args": []}
HA = {"name": "ha", "url": "http://h/it's", "token": "s3cret"}


class Base(unittest.TestCase):
    def setUp(self):
        self.d = Path(tempfile.mkdtemp())
        self.c = self.d / "config.toml"

    def data(self):
        return tomllib.loads(self.c.read_text())

    def servers(self):
        """Resolve servers the way OpenJarvis does."""
        raw = self.data()["tools"]["mcp"]["servers"]
        v = json.loads(raw if raw.lstrip()[:1] in ("[", "{") else (self.d / raw).read_text())
        return v if isinstance(v, list) else [v]


class Register(Base):
    def test_creates_missing_config(self):
        R.register(self.c, ENTRY)
        self.assertEqual(self.servers(), [ENTRY])

    def test_adds_section_and_keeps_everything_else(self):
        self.c.write_text('# mine\n[agent]\ntools = ""  # note\n')
        R.register(self.c, ENTRY)
        self.assertTrue(self.c.read_text().startswith('# mine\n[agent]\ntools = ""  # note\n'))
        self.assertEqual(self.servers(), [ENTRY])

    def test_default_openjarvis_section_without_servers(self):
        self.c.write_text("[tools.mcp]\nenabled = true\n\n[server]\nport = 8000\n")
        R.register(self.c, ENTRY)
        self.assertEqual(self.servers(), [ENTRY])
        self.assertEqual(self.data()["server"], {"port": 8000})

    def test_inline_servers_are_kept(self):
        self.c.write_text(f"[tools.mcp]\nservers = {json.dumps(json.dumps([HA]))} # keep\nenabled = true\n[x]\na=1\n")
        R.register(self.c, ENTRY)
        self.assertEqual(self.servers(), [HA, ENTRY])
        self.assertEqual(self.data()["x"], {"a": 1})

    def test_external_file_is_extended(self):
        self.c.write_text('[tools.mcp]\nservers = "mine.json"\n')
        (self.d / "mine.json").write_text(json.dumps(HA))
        R.register(self.c, ENTRY)
        self.assertEqual(self.servers(), [HA, ENTRY])
        self.assertEqual(self.data()["tools"]["mcp"]["servers"], "mine.json")

    def test_absolute_path_inside_a_distro_is_mapped_to_its_rootfs(self):
        (self.d / "etc").mkdir()
        (self.d / "etc/m.json").write_text("[]")
        self.c.write_text('[tools.mcp]\nservers = "/etc/m.json"\n')
        R.register(self.c, ENTRY, rootfs=self.d)
        self.assertEqual(json.loads((self.d / "etc/m.json").read_text()), [ENTRY])

    def test_twice_is_the_same_as_once(self):
        R.register(self.c, ENTRY)
        a = self.c.read_text()
        R.register(self.c, ENTRY)
        self.assertEqual((self.c.read_text(), self.servers()), (a, [ENTRY]))

    def test_changed_entry_replaces_old_one(self):
        R.register(self.c, ENTRY)
        new = {"name": "jarvis-root", "url": "http://127.0.0.1:1/mcp"}
        R.register(self.c, new)
        self.assertEqual(self.servers(), [new])

    def refused(self, text):
        self.c.write_text(text)
        with self.assertRaises(R.RegisterError):
            R.register(self.c, ENTRY)
        self.assertEqual(self.c.read_text(), text)
        self.assertEqual([p.name for p in self.d.iterdir()], ["config.toml"])

    def test_unsupported_shapes_are_left_untouched(self):
        for t in ('[tools]\nmcp = {enabled = true}\n',          # inline table
                  '[tools.mcp]\nservers = [{name = "x"}]\n',     # native array
                  '[tools.mcp]\nservers = """[\n]"""\n',         # multi-line string
                  '[tools.mcp]\nservers = "gone.json"\n',        # missing file
                  '[tools.mcp]\nservers = "[oops"\n',            # bad JSON
                  '[tools.mcp\n'):                               # bad TOML
            with self.subTest(t):
                self.refused(t)

    def test_header_inside_a_multiline_string_is_not_mistaken_for_the_section(self):
        self.refused('p = """\n[tools.mcp]\n"""\n[tools]\nmcp = {}\n')

    def test_original_is_backed_up_and_mode_kept(self):
        self.c.write_text("[a]\nb=1\n")
        self.c.chmod(0o600)
        R.register(self.c, ENTRY)
        self.assertEqual((self.d / "config.toml.before-jarvis-root").read_text(), "[a]\nb=1\n")
        self.assertEqual(stat.S_IMODE(self.c.stat().st_mode), 0o600)
        self.assertEqual(stat.S_IMODE((self.d / R.OWN_FILE).stat().st_mode), 0o600)

    def test_files_holding_the_token_become_private(self):
        entry = {"name": "jarvis-root", "url": "http://127.0.0.1:1/mcp", "token": "t"}
        self.c.write_text(f"[tools.mcp]\nservers = {json.dumps(json.dumps([HA]))}\n"); self.c.chmod(0o644)
        R.register(self.c, entry)
        self.assertEqual(stat.S_IMODE(self.c.stat().st_mode), 0o600)
        d = self.d / "two"; d.mkdir()
        (d / "mine.json").write_text("[]"); (d / "mine.json").chmod(0o644)
        (d / "config.toml").write_text('[tools.mcp]\nservers = "mine.json"\n')
        R.register(d / "config.toml", entry)
        self.assertEqual(stat.S_IMODE((d / "mine.json").stat().st_mode), 0o600)

    def test_symlinked_config_stays_a_symlink(self):
        (self.d / "real.toml").write_text("[a]\nb=1\n")
        self.c.symlink_to(self.d / "real.toml")
        R.register(self.c, ENTRY)
        self.assertTrue(self.c.is_symlink())
        self.assertEqual(self.servers(), [ENTRY])

    def test_warns_when_openjarvis_would_hide_the_tools(self):
        self.c.write_text('[agent]\ndefault_agent = "simple"\ntools = "calculator"\n[tools.mcp]\nenabled = false\n')
        notes = " ".join(R.register(self.c, ENTRY))
        for word in ("enabled = false", "calculator", "orchestrator"):
            self.assertIn(word, notes)
        self.assertIs(self.data()["tools"]["mcp"]["enabled"], False)


class Unregister(Base):
    def roundtrip(self, text):
        self.c.write_text(text)
        R.register(self.c, ENTRY)
        R.unregister(self.c)
        return self.data()

    def test_default_section_roundtrip(self):
        t = "[tools.mcp]\nenabled = true\n\n[server]\nport = 1\n"
        self.assertEqual(self.roundtrip(t), tomllib.loads(t))
        self.assertFalse((self.d / R.OWN_FILE).exists())

    def test_section_we_added_is_removed_again(self):
        t = "# mine\n[a]\nb = 1\n"
        self.roundtrip(t)
        self.assertEqual(self.c.read_text(), t)

    def test_section_we_added_is_removed_after_a_reinstall_too(self):
        t = "[a]\nb = 1\n"
        self.c.write_text(t)
        R.register(self.c, ENTRY); R.register(self.c, {**ENTRY, "command": "/y"})
        R.unregister(self.c)
        self.assertEqual(self.c.read_text(), t)

    def test_section_we_added_stays_if_the_user_put_something_in_it(self):
        self.c.write_text("[a]\nb = 1\n")
        R.register(self.c, ENTRY)
        self.c.write_text(self.c.read_text().replace("enabled = true", "enabled = false"))
        R.unregister(self.c)
        self.assertEqual(self.data()["tools"], {"mcp": {"enabled": False}})

    def test_config_we_created_is_removed(self):
        R.register(self.c, ENTRY)
        R.unregister(self.c)
        self.assertFalse(self.c.exists())

    def test_inline_roundtrip(self):
        t = f"[tools.mcp]\nservers = {json.dumps(json.dumps([HA]))}\n"
        self.assertEqual(self.roundtrip(t), tomllib.loads(t))

    def test_user_file_keeps_other_servers(self):
        (self.d / "mine.json").write_text(json.dumps([HA]))
        self.roundtrip('[tools.mcp]\nservers = "mine.json"\n')
        self.assertEqual(self.servers(), [HA])

    def test_server_the_user_added_to_our_file_survives(self):
        R.register(self.c, ENTRY)
        (self.d / R.OWN_FILE).write_text(json.dumps([ENTRY, HA]))
        R.unregister(self.c)
        self.assertEqual(self.servers(), [HA])

    def test_not_registered_or_missing_is_fine(self):
        R.unregister(self.c)
        self.assertFalse(self.c.exists())
        self.c.write_text("[a]\nb=1\n")
        R.unregister(self.c)
        self.assertEqual(self.c.read_text(), "[a]\nb=1\n")


if __name__ == "__main__":
    unittest.main()
