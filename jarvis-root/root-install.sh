#!/system/bin/sh
# The root half of the install. Run install.sh in Termux first, then this as root:
#   su -c 'sh /path/to/jarvis-root/root-install.sh'
# Everything it adds is in /data/adb/jarvis-root, plus one boot script in /data/adb/service.d.
set -eu
umask 077
SRC=$(cd "$(dirname "$0")" && pwd)
export TERMUX_FILES="${TERMUX_FILES:-/data/data/com.termux/files}"
ADB=${JARVIS_ADB_DIR:-/data/adb}
BASE=$ADB/jarvis-root
H=$TERMUX_FILES/home/.jarvis-root
fail() { echo "$1" >&2; exit 1; }

[ "$(id -u)" = 0 ] || fail "This part needs root."
# Some root apps give user id 0 with every power (capability) removed. The last two
# hex digits hold the ones needed here: CHOWN, DAC_OVERRIDE, KILL, SETGID and SETUID.
caps=$(sed -n 's/^CapEff:[[:space:]]*//p' "${JARVIS_STATUS_FILE:-/proc/self/status}")
[ -n "$caps" ] && [ $(( 0x${caps#"${caps%??}"} & 0xE3 )) -eq $(( 0xE3 )) ] ||
  fail "This root has its powers (capabilities) removed, so it can't be used. Try from a computer with adb."
if [ "${1:-}" = "--check" ]; then exit 0; fi

[ -f "$H/for-root.json" ] && [ -d "$H/python" ] || fail "Run install.sh in Termux first."
[ -z "$(find "$H/python" -type l)" ] || fail "The Python copy contains links. Run install.sh in Termux again."

echo "[1/4] Copying programs to $BASE"
NEW=$BASE/new
mkdir -p "$BASE"
chmod 700 "$BASE"
# On failure, also remove the folder if this run created it and it is still empty.
trap 'rm -rf "${BASE:?}/new"; rmdir "$BASE" 2>/dev/null || true' EXIT
rm -rf "${NEW:?}"
mkdir -p "$NEW/app"
cp -R "$H/python" "$NEW/python"
cp -R "$SRC/jarvis_root" "$SRC/run.py" "$NEW/app/"
cp "$SRC/run" "$SRC/rootctl" "$NEW/"
chown -R 0:0 "$NEW"
chmod -R go-rwx "$NEW"

echo "[2/4] Checking that root uses only its own copy"
sh "$NEW/run" verify

echo "[3/4] Saving settings"
JARVIS_STATE="$BASE/state" sh "$NEW/run" setup "$H/for-root.json"

echo "[4/4] Installing the boot script"
if [ -z "${JARVIS_NO_START:-}" ]; then sh "$NEW/rootctl" kill; fi
for f in app python run rootctl; do
  rm -rf "${BASE:?}/$f"
  mv "$NEW/$f" "$BASE/$f"
done
mkdir -p "$ADB/service.d"
cp "$SRC/boot/99-jarvis-root.sh" "$ADB/service.d/99-jarvis-root.sh"
chown 0:0 "$ADB/service.d/99-jarvis-root.sh"
chmod 755 "$ADB/service.d/99-jarvis-root.sh"
if [ -z "${JARVIS_NO_START:-}" ]; then
  sh "$BASE/rootctl" start
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
    sleep 1
    if sh "$BASE/run" status >/dev/null 2>&1; then break; fi
  done
  sh "$BASE/run" status || fail "The tool server did not start. See: sh $BASE/rootctl logs"
fi
echo "Done. Restart OpenJarvis so it finds the tools."
