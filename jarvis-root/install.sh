#!/data/data/com.termux/files/usr/bin/bash
# Run in Termux:  bash install.sh
# Options:  --distro NAME   --openjarvis-dir FOLDER   (only needed if it asks)
# This half needs no root. It ends by running root-install.sh, or telling you how to.
set -eu
if [ -z "${PREFIX:-}" ] || [ ! -d "$PREFIX/bin" ]; then
  echo "Run this in Termux itself, not inside Ubuntu, Debian or another Linux environment." >&2
  exit 1
fi
umask 077
SRC=$(cd "$(dirname "$0")" && pwd)
APP=$HOME/jarvis-root
export TERMUX_FILES=${TERMUX_FILES:-/data/data/com.termux/files}
export JARVIS_ROOT_HOME=$HOME/.jarvis-root PYTHONDONTWRITEBYTECODE=1

echo "[1/4] Checking Python and OpenJarvis"
command -v python >/dev/null || pkg install -y python
python -c 'import sys; sys.exit(sys.version_info < (3, 11))' ||
  { echo "Python 3.11 or newer is needed. Run: pkg upgrade python" >&2; exit 1; }
PYTHONPATH=$SRC python -m jarvis_root.setup check "$@"

echo "[2/4] Copying files to $APP"
if [ "$SRC" != "$APP" ]; then
  mkdir -p "$APP"
  rm -rf "${APP:?}/jarvis_root" "${APP:?}/boot"
  cp -R "$SRC/jarvis_root" "$SRC/boot" "$SRC/jarvisctl" "$SRC/install.sh" "$SRC/uninstall.sh" \
        "$SRC/root-install.sh" "$SRC/rootctl" "$SRC/run" "$SRC/run.py" "$APP/"
fi
cp "$APP/jarvisctl" "$PREFIX/bin/jarvisctl"
chmod 755 "$PREFIX/bin/jarvisctl"

echo "[3/4] Adding the tools to OpenJarvis"
PYTHONPATH=$APP python -m jarvis_root.setup install "$@"

echo "[4/4] Setting up the keeper"
mkdir -p "$HOME/.termux/boot"
cp "$APP/boot/termux-boot-jarvis.sh" "$HOME/.termux/boot/jarvis-root.sh"
chmod 755 "$HOME/.termux/boot/jarvis-root.sh"
rm -f "$HOME/.termux/boot/jarvis.sh" "$PREFIX/bin/jarvis-root-mcp"   # from earlier versions
if [ -z "${JARVIS_NO_START:-}" ]; then
  pkill -f '[-]m jarvis_root[.]keeper' || true
  "$PREFIX/bin/jarvisctl" start
fi

echo
if command -v su >/dev/null && su -c "sh '$APP/root-install.sh' --check" >/dev/null 2>&1; then
  echo "Termux has full root, so I'll do the root half too."
  su -c "sh '$APP/root-install.sh'"
else
  cat <<TXT
The Termux half is done. The root half is left, and Termux doesn't have full root.
That's fine, and safer. From a computer with adb, in the folder that holds jarvis-root:
  adb push jarvis-root /data/local/tmp/
  adb shell "su -c 'sh /data/local/tmp/jarvis-root/root-install.sh'"
TXT
fi
cat <<'TXT'

Then, if you haven't already:
  - Restart OpenJarvis, so it finds the new tools.
  - Settings > Apps > Termux > Battery > Unrestricted.
  - Install the Termux:Boot app from F-Droid and open it once.
TXT
