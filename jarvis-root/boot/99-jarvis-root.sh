#!/system/bin/sh
# Magisk late_start service: installed to /data/adb/service.d/ (runs as root every boot).
# Starts the jarvis-root sentinel and restarts it forever if it ever exits.
PREFIX=/data/data/com.termux/files/usr
TERMUX_HOME=/data/data/com.termux/files/home
APP=$TERMUX_HOME/jarvis-root
export JARVIS_ROOT_HOME=$TERMUX_HOME/.jarvis-root
export PREFIX HOME=$TERMUX_HOME LD_LIBRARY_PATH=$PREFIX/lib PYTHONPATH=$APP
export PATH=$PREFIX/bin:/system/bin:/system/xbin:/sbin
LOG=$JARVIS_ROOT_HOME/sentinel.log

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 5; done
sleep 20                                    # let storage/network settle
umask 000                                   # shared files readable/writable by the Termux user
mkdir -p "$JARVIS_ROOT_HOME"
echo $$ > "$JARVIS_ROOT_HOME/supervisor.pid"

TUID=$(stat -c %u /data/data/com.termux)
backoff=5
while true; do
  [ -f "$JARVIS_ROOT_HOME/DISABLED" ] && { sleep 60; continue; }
  chown -R "$TUID:$TUID" "$JARVIS_ROOT_HOME" 2>/dev/null
  start=$(date +%s)
  echo "[$(date)] starting sentinel" >> "$LOG"
  "$PREFIX/bin/python" -m jarvis_root.sentinel >> "$LOG" 2>&1
  echo "[$(date)] sentinel exited ($?)" >> "$LOG"
  # crash-loop protection: back off up to 5 min, reset after a healthy run
  if [ $(( $(date +%s) - start )) -gt 300 ]; then backoff=5; else backoff=$(( backoff * 2 )); fi
  [ $backoff -gt 300 ] && backoff=300
  sleep $backoff
done
