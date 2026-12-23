"""Find OpenJarvis: in plain Termux, or in a Linux environment (proot-distro) inside it."""
import os
import re
import shlex
import shutil
from dataclasses import dataclass
from pathlib import Path


class NotFound(RuntimeError):
    pass


@dataclass
class Install:
    kind: str                    # "termux", "proot" or "custom"
    config_dir: Path             # real path of the OpenJarvis folder
    jarvis: str | None = None    # path of the jarvis command, as seen where it runs
    distro: str | None = None
    user: str | None = None
    rootfs: Path | None = None
    shortcut: bool = False       # the Termux command only opens a Linux environment

    @property
    def label(self):
        return f"{self.distro} (user {self.user})" if self.kind == "proot" else self.kind

    def start_cmd(self, port):
        """Shell command that starts the OpenJarvis server from Termux."""
        if not self.jarvis:
            return None
        cmd = f"{shlex.quote(self.jarvis)} serve --host 127.0.0.1 --port {port}"
        if self.kind == "proot":
            return f"proot-distro login {shlex.quote(self.distro)} --user {shlex.quote(self.user)} -- {cmd}"
        return cmd


def _binary(home, root=None):
    """The jarvis command for a home folder. Links may point inside the distro, so don't follow them."""
    inside = Path("/") / home.relative_to(root) if root else home
    if os.path.lexists(home / ".local/bin/jarvis"):
        return str(inside / ".local/bin/jarvis")
    if root:
        for p in ("usr/local/bin/jarvis", "usr/bin/jarvis"):
            if os.path.lexists(root / p):
                return "/" + p
    return None


def _is_shortcut(command):
    """True for a script that starts the real jarvis inside a Linux environment."""
    try:
        with open(command, "rb") as fh:
            text = fh.read(65536)
    except OSError:
        return False
    return text.startswith(b"#!") and re.search(rb"\b(proot|chroot)", text) is not None


def _rootfs(prefix):
    base = prefix / "var/lib/proot-distro"
    for p in sorted(base.glob("containers/*/rootfs")):     # proot-distro 5
        yield p.parent.name, p
    for p in sorted(base.glob("installed-rootfs/*")):      # proot-distro 4 and older
        yield p.name, p


def find(home, prefix, env=os.environ):
    """Every OpenJarvis on this phone that we know how to look for."""
    home, prefix = Path(home), Path(prefix)
    found = []
    if env.get("OPENJARVIS_HOME"):
        cfg = Path(env["OPENJARVIS_HOME"]).expanduser()
    elif env.get("XDG_DATA_HOME"):
        cfg = Path(env["XDG_DATA_HOME"]) / "openjarvis"
    else:
        cfg = home / ".openjarvis"
    jarvis = _binary(home)
    if not jarvis and (prefix / "bin/jarvis").exists():
        jarvis = str(prefix / "bin/jarvis")
    if not jarvis and env.get("PATH"):
        jarvis = shutil.which("jarvis", path=env["PATH"])
    shortcut = bool(jarvis) and _is_shortcut(jarvis)
    if shortcut:
        jarvis = None
    if cfg.is_dir() or jarvis:
        found.append(Install("termux", cfg, jarvis, shortcut=shortcut))
    for name, root in _rootfs(prefix):
        for h in [root / "root", *sorted(root.glob("home/*"))]:
            personal = os.path.lexists(h / ".local/bin/jarvis")
            if (h / ".openjarvis").is_dir() or personal:
                user = "root" if h == root / "root" else h.name
                found.append(Install("proot", h / ".openjarvis", _binary(h, root), name, user, root))
    return found


def choose(found, distro=None, openjarvis_dir=None):
    if openjarvis_dir:
        d = Path(openjarvis_dir).expanduser().resolve()
        if not d.is_dir():
            raise NotFound(f"{d} is not a folder")
        for i in found:
            if i.config_dir.resolve() == d:
                return i
        return Install("custom", d)
    if distro:
        found = [i for i in found if distro in (i.distro, i.kind)]
    else:
        found = [i for i in found if not i.shortcut] or found
    # A folder with no jarvis command is probably a leftover, so prefer the ones that have it.
    best = [i for i in found if i.jarvis] or found
    if len(best) == 1:
        return best[0]
    if not best:
        raise NotFound("Could not find OpenJarvis in Termux or in a proot-distro Linux environment.\n"
                       "If it is somewhere else, find the folder that holds its config.toml and run:\n"
                       "  bash install.sh --openjarvis-dir /path/to/.openjarvis")
    names = [i.distro or i.kind for i in best]
    raise NotFound("Found more than one OpenJarvis. Choose one:\n" + "\n".join(
        f"  bash install.sh --distro {n}    ({i.config_dir})" if names.count(n) == 1
        else f"  bash install.sh --openjarvis-dir {shlex.quote(str(i.config_dir))}"
        for n, i in zip(names, best)))
