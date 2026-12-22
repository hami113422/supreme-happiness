#!/system/bin/sh
# Copied to /data/adb/service.d, where Magisk, KernelSU and APatch run it as root at every boot.
# Starts the sentinel and starts it again whenever it exits.
TERMUX_FILES=/data/data/com.termux/files
PY=$TERMUX_FILES/usr/bin/python
APP=$TERMUX_FILES/home/jarvis-root
H=$TERMUX_FILES/home/.jarvis-root
export TERMUX_FILES HOME=$TERMUX_FILES/home JARVIS_ROOT_HOME=$H PYTHONPATH=$APP PYTHONDONTWRITEBYTECODE=1
export PATH=/system/bin:/system/xbin:/sbin
unset LD_PRELOAD LD_LIBRARY_PATH
umask 022   # Termux must be able to read the logs

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 5; done
# Termux's files stay encrypted until the first unlock after a restart.
until [ -x "$PY" ] && [ -d "$H" ]; do sleep 10; done

backoff=5
while true; do
  if [ -f "$H/DISABLED" ]; then sleep 10; continue; fi
  start=$(date +%s)
  {
    echo "[$(date)] starting sentinel"
    "$PY" -m jarvis_root.sentinel
    echo "[$(date)] sentinel exited ($?)"
  } >> "$H/sentinel.log" 2>&1
  # Wait longer each time it crashes quickly, up to 5 minutes.
  if [ $(( $(date +%s) - start )) -gt 300 ]; then backoff=5; else backoff=$(( backoff * 2 )); fi
  [ $backoff -gt 300 ] && backoff=300
  sleep $backoff
done
