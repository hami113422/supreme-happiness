#!/system/bin/sh
# In /data/adb/service.d, where Magisk, KernelSU and APatch run it as root at every boot.
# Keeps the root tool server and the sentinel running.
export TERMUX_FILES="${TERMUX_FILES:-/data/data/com.termux/files}"
BASE=${JARVIS_ADB_DIR:-/data/adb}/jarvis-root
umask 077

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 5; done
if [ -f "$BASE/state/PAUSED" ]; then exit 0; fi
# Termux's files stay encrypted until the first unlock after a restart.
until [ -d "$TERMUX_FILES/home" ]; do sleep 10; done

keep() {
  log=$BASE/state/$1.log
  backoff=5
  while [ -f "$BASE/run" ]; do
    start=$(date +%s)
    sh "$BASE/run" "$1" >> "$log" 2>&1
    echo "[$(date)] $1 exited ($?)" >> "$log"
    # Wait longer each time it stops quickly, up to 5 minutes.
    if [ $(( $(date +%s) - start )) -gt 300 ]; then backoff=5; else backoff=$(( backoff * 2 )); fi
    if [ $backoff -gt 300 ]; then backoff=300; fi
    sleep $backoff
  done
}
keep server &
keep sentinel &
wait
