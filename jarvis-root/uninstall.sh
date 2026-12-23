#!/data/data/com.termux/files/usr/bin/bash
# Removes the Termux half:  bash uninstall.sh [--purge]
# Settings stay unless you add --purge. Ends with how to remove the root half.
set -u
APP=$HOME/jarvis-root
SRC=$(cd "$(dirname "$0")" && pwd)
export TERMUX_FILES=${TERMUX_FILES:-/data/data/com.termux/files}
export JARVIS_ROOT_HOME=$HOME/.jarvis-root PYTHONDONTWRITEBYTECODE=1
failed=0
cd "$HOME" || exit 1

pkill -f '[.]termux/boot/jarvis-root[.]sh'
pkill -f '[-]m jarvis_root[.]keeper'
echo "Removing the tools from OpenJarvis"
if ! PYTHONPATH=$SRC python -m jarvis_root.setup uninstall; then
  echo "Remove the server called jarvis-root from OpenJarvis's [tools.mcp] section by hand." >&2
  failed=1
fi
rm -f "$HOME/.termux/boot/jarvis-root.sh" "$HOME/.termux/boot/jarvis.sh" \
      "$PREFIX/bin/jarvis-root-mcp" "$PREFIX/bin/jarvisctl"
if [ "${1:-}" = "--purge" ]; then
  rm -rf "$HOME/.jarvis-root"
else
  rm -rf "$HOME/.jarvis-root/python" "$HOME/.jarvis-root/for-root.json" "$HOME/.jarvis-root/DISABLED"
fi
# Never delete a git checkout.
[ -e "$APP/.git" ] || rm -rf "$APP"
[ "$failed" = 0 ] && echo "The Termux half is gone. Restart OpenJarvis so it forgets the tools."
echo "To remove the root half, from a computer with adb:"
echo "  adb shell \"su -c 'sh /data/adb/jarvis-root/rootctl uninstall ${1:-}'\""
exit "$failed"
