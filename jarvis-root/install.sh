#!/data/data/com.termux/files/usr/bin/bash
# Run inside Termux on the rooted phone:  bash install.sh
set -e
APP=$HOME/jarvis-root
H=$HOME/.jarvis-root
OJ=$HOME/.openjarvis

echo "[1/6] checking root"; su -c id | grep -q "uid=0" || { echo "No root (grant Termux in Magisk)"; exit 1; }
echo "[2/6] packages";      pkg install -y python procps termux-api >/dev/null 2>&1 || true

echo "[3/6] files"
SRC=$(cd "$(dirname "$0")" && pwd)
[ "$SRC" != "$APP" ] && { mkdir -p "$APP"; cp -r "$SRC"/jarvis_root "$SRC"/boot "$SRC"/jarvisctl "$APP"/; }
mkdir -p "$H"
[ -f "$H/config.json" ] || PYTHONPATH=$APP python -c 'import json;from jarvis_root.config import DEFAULTS;print(json.dumps(DEFAULTS,indent=1))' > "$H/config.json"
install -m 755 "$APP/jarvisctl" "$PREFIX/bin/jarvisctl"

echo "[4/6] boot persistence (Magisk service.d + Termux:Boot)"
su -c "mkdir -p /data/adb/service.d && cp $APP/boot/99-jarvis-root.sh /data/adb/service.d/ && chmod 755 /data/adb/service.d/99-jarvis-root.sh"
mkdir -p "$HOME/.termux/boot" && install -m 755 "$APP/boot/termux-boot-jarvis.sh" "$HOME/.termux/boot/jarvis.sh"

echo "[5/6] registering MCP server with OpenJarvis"
mkdir -p "$OJ"
cat > "$PREFIX/bin/jarvis-root-mcp" <<SH
#!$PREFIX/bin/sh
export PYTHONPATH=$APP JARVIS_ROOT_HOME=$H
exec $PREFIX/bin/python -m jarvis_root.mcp_server
SH
chmod 755 "$PREFIX/bin/jarvis-root-mcp"
echo '[{"name": "jarvis-root", "command": "'"$PREFIX"'/bin/jarvis-root-mcp", "args": []}]' > "$OJ/jarvis-root-mcp.json"
if [ -f "$OJ/config.toml" ] && grep -q '^\[tools.mcp\]' "$OJ/config.toml"; then
  echo "  !! [tools.mcp] already exists in $OJ/config.toml."
  echo "     Add the object from $OJ/jarvis-root-mcp.json to your existing servers list by hand."
else
  printf '\n[tools.mcp]\nenabled = true\nservers = "jarvis-root-mcp.json"\n' >> "$OJ/config.toml"
  echo "  added [tools.mcp] to $OJ/config.toml"
fi

echo "[6/6] starting sentinel now"
su -c "nohup /data/adb/service.d/99-jarvis-root.sh >/dev/null 2>&1 &"
sleep 2; jarvisctl tick || true
echo
echo "Done. Also do once:  Settings > Apps > Termux > Battery > Unrestricted"
echo "and install the Termux:Boot app (F-Droid) and open it once."
echo "Control with: jarvisctl status | events | stop | start | config"
