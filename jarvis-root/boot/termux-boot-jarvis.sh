#!/data/data/com.termux/files/usr/bin/sh
# Termux:Boot fallback (~/.termux/boot/). Keeps the device awake-capable for Termux,
# starts OpenJarvis, and starts the Magisk supervisor if it is not already running.
termux-wake-lock 2>/dev/null
cd ~
pgrep -f "jarvis serve" >/dev/null || nohup jarvis serve --host 127.0.0.1 --port 8000 >> ~/.jarvis-root/jarvis.log 2>&1 &
if ! su -c 'kill -0 $(cat /data/data/com.termux/files/home/.jarvis-root/supervisor.pid) 2>/dev/null'; then
  su -c 'nohup /data/adb/service.d/99-jarvis-root.sh >/dev/null 2>&1 &'
fi
