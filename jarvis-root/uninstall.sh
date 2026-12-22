#!/data/data/com.termux/files/usr/bin/bash
# Removes jarvis-root:  bash uninstall.sh [--purge]
# Settings, logs and backups stay unless you add --purge.
set -u
APP=$HOME/jarvis-root
SRC=$(cd "$(dirname "$0")" && pwd)
export TERMUX_FILES=${TERMUX_FILES:-/data/data/com.termux/files}
export JARVIS_ROOT_HOME=$HOME/.jarvis-root PYTHONDONTWRITEBYTECODE=1
ADB=${JARVIS_ADB_DIR:-/data/adb}
failed=0
cd "$HOME" || exit 1

. "$SRC/rootcheck.sh"
if ! check_root; then
  echo "Nothing was removed." >&2
  echo "Without root, $ADB/service.d/99-jarvis-root.sh would keep starting the sentinel at boot." >&2
  exit 1
fi

echo "Stopping"
sh "$SRC/jarvisctl" stop >/dev/null 2>&1
su -c "pkill -f '[9]9-jarvis-root[.]sh'"
pkill -f '[-]m jarvis_root[.]keeper'
# The sentinel puts battery saver and CPU speed back before it exits. Give it time.
for _ in 1 2 3 4 5 6 7 8 9 10; do
  su -c "pgrep -f '[-]m jarvis_root[.]sentinel'" >/dev/null 2>&1 || break
  sleep 1
done
pkill -f '[-]m jarvis_root[.]mcp_server'

echo "Removing the tools from OpenJarvis"
if ! PYTHONPATH=$SRC python -m jarvis_root.setup uninstall; then
  echo "Remove the server called jarvis-root from OpenJarvis's [tools.mcp] section by hand." >&2
  failed=1
fi

echo "Removing files"
su -c "rm -f '$ADB/service.d/99-jarvis-root.sh'" || failed=1
rm -f "$HOME/.termux/boot/jarvis-root.sh" "$HOME/.termux/boot/jarvis.sh" \
      "$PREFIX/bin/jarvis-root-mcp" "$PREFIX/bin/jarvisctl"
if [ "${1:-}" = "--purge" ]; then
  su -c "rm -rf '$HOME/.jarvis-root' '$ADB/jarvis-root'" || failed=1
else
  # Let a later install start fresh instead of staying paused.
  su -c "rm -f '$HOME/.jarvis-root/DISABLED'"
  [ -d "$HOME/.jarvis-root" ] && echo "Kept settings in ~/.jarvis-root and backups in $ADB/jarvis-root (--purge removes both)."
fi
# Never delete a git checkout or a copy the user unpacked somewhere else.
[ -e "$APP/.git" ] || su -c "rm -rf '$APP'" || failed=1
[ "$failed" = 0 ] && echo "Done. Restart OpenJarvis so it forgets the tools."
exit "$failed"
