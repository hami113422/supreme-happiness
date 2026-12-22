#!/data/data/com.termux/files/usr/bin/bash
# Run in Termux on the rooted phone:  bash install.sh
# Options:  --distro NAME   --openjarvis-dir FOLDER   (only needed if it asks)
set -eu
if [ -z "${PREFIX:-}" ] || [ ! -d "$PREFIX/bin" ]; then
  echo "Run this in Termux itself, not inside Ubuntu, Debian or another Linux environment." >&2
  exit 1
fi
SRC=$(cd "$(dirname "$0")" && pwd)
APP=$HOME/jarvis-root
export TERMUX_FILES=${TERMUX_FILES:-/data/data/com.termux/files}
export JARVIS_ROOT_HOME=$HOME/.jarvis-root PYTHONDONTWRITEBYTECODE=1
ADB=${JARVIS_ADB_DIR:-/data/adb}

echo "[1/5] Checking root, Python and OpenJarvis"
if ! su -c id 2>/dev/null | grep -q "uid=0"; then
  echo "No root access. Open Magisk, allow Termux under Superuser, and run this again." >&2
  exit 1
fi
command -v python >/dev/null || pkg install -y python
python -c 'import sys; sys.exit(sys.version_info < (3, 11))' ||
  { echo "Python 3.11 or newer is needed. Run: pkg upgrade python" >&2; exit 1; }
PYTHONPATH=$SRC python -m jarvis_root.setup check "$@"

echo "[2/5] Copying files to $APP"
if [ "$SRC" != "$APP" ]; then
  mkdir -p "$APP"
  rm -rf "${APP:?}/jarvis_root" "${APP:?}/boot"
  cp -R "$SRC/jarvis_root" "$SRC/boot" "$SRC/jarvisctl" "$SRC/install.sh" "$SRC/uninstall.sh" "$APP/"
fi
cat > "$PREFIX/bin/jarvis-root-mcp" <<SH
#!$PREFIX/bin/sh
export PYTHONPATH='$APP' JARVIS_ROOT_HOME='$JARVIS_ROOT_HOME' TERMUX_FILES='$TERMUX_FILES'
exec '$PREFIX/bin/python' -m jarvis_root.mcp_server
SH
cp "$APP/jarvisctl" "$PREFIX/bin/jarvisctl"
chmod 755 "$PREFIX/bin/jarvis-root-mcp" "$PREFIX/bin/jarvisctl"

echo "[3/5] Adding the tools to OpenJarvis"
PYTHONPATH=$APP python -m jarvis_root.setup install "$@"

echo "[4/5] Setting up start on boot"
if [ -z "${JARVIS_NO_START:-}" ]; then   # stop an earlier version before replacing its script
  "$PREFIX/bin/jarvisctl" stop >/dev/null 2>&1 || true
  su -c "pkill -f '[9]9-jarvis-root.sh'" || true
  pkill -f '[j]arvis_root.keeper' || true
  pkill -f '[j]arvis_root.mcp_server --http' || true
fi
su -c "mkdir -p '$ADB/service.d' && cp '$APP/boot/99-jarvis-root.sh' '$ADB/service.d/99-jarvis-root.sh' && chmod 755 '$ADB/service.d/99-jarvis-root.sh'"
mkdir -p "$HOME/.termux/boot"
rm -f "$HOME/.termux/boot/jarvis.sh"   # name used by the first version
cp "$APP/boot/termux-boot-jarvis.sh" "$HOME/.termux/boot/jarvis-root.sh"
chmod 755 "$HOME/.termux/boot/jarvis-root.sh"

echo "[5/5] Starting"
if [ -z "${JARVIS_NO_START:-}" ]; then
  "$PREFIX/bin/jarvisctl" start
fi
cat <<'TXT'

Done. Three things only you can do:
  1. Restart OpenJarvis, so it finds the new tools.
  2. Settings > Apps > Termux > Battery > Unrestricted.
  3. Install the Termux:Boot app from F-Droid and open it once.
Check on it with: jarvisctl status
Remove it with:   jarvisctl uninstall
TXT
