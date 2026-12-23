#!/data/data/com.termux/files/usr/bin/sh
# Copied to ~/.termux/boot, where the Termux:Boot app runs it at startup.
# Also started by: jarvisctl start
#
# This must keep running. When a Termux:Boot script ends, Android soon kills everything it
# left in the background: https://github.com/termux/termux-boot/issues/5
export TERMUX_FILES="${TERMUX_FILES:-/data/data/com.termux/files}"
export PREFIX="$TERMUX_FILES/usr" HOME="$TERMUX_FILES/home"
export PATH="$PREFIX/bin:$PATH"
H=$HOME/.jarvis-root
APP=$HOME/jarvis-root
export JARVIS_ROOT_HOME="$H" PYTHONPATH="$APP" PYTHONDONTWRITEBYTECODE=1

# In the background, so a slow answer from Android can't hold up the rest.
termux-wake-lock >/dev/null 2>&1 &

first=${JARVIS_RETRY:-10}
wait=$first
while [ -d "$APP/jarvis_root" ]; do   # ends after an uninstall
  start=$(date +%s)
  echo "[$(date)] starting keeper" >> "$H/keeper.log"
  python -m jarvis_root.keeper >> "$H/keeper.log" 2>&1
  echo "[$(date)] keeper ended ($?)" >> "$H/keeper.log"
  # Wait longer each time it ends quickly, up to 5 minutes.
  if [ $(( $(date +%s) - start )) -gt 300 ]; then wait=$first; fi
  sleep "$wait"
  wait=$(( wait * 2 ))
  if [ "$wait" -gt 300 ]; then wait=300; fi
done
