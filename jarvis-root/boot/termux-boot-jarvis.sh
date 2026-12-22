#!/data/data/com.termux/files/usr/bin/sh
# Copied to ~/.termux/boot. The Termux:Boot app runs it at startup.
termux-wake-lock 2>/dev/null
[ -f "$HOME/.jarvis-root/DISABLED" ] || exec /data/data/com.termux/files/usr/bin/jarvisctl start
