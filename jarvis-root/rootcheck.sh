# shellcheck shell=bash
# Used by install.sh and uninstall.sh. KernelSU-based root apps can give an app
# user id 0 with every power removed, so "uid=0" alone proves nothing.
check_root() {
  local out caps
  # shellcheck disable=SC2016
  out=$(su -c 'id -u; grep CapEff /proc/self/status' 2>/dev/null) || true
  if [ "$(printf '%s\n' "$out" | head -n 1)" != 0 ]; then
    echo "No root access. Open your root app (Magisk, KernelSU, ReSukiSU or similar)," >&2
    echo "allow Termux under Superuser, and run this again." >&2
    return 1
  fi
  caps=$(printf '%s\n' "$out" | sed -n 's/^CapEff:[[:space:]]*\([0-9a-fA-F]\{1,16\}\)$/\1/p')
  # Needed: CHOWN (0), DAC_OVERRIDE (1), KILL (5), SETGID (6), SETUID (7).
  if [ -z "$caps" ] || [ $(( 0x$caps & 0xE3 )) -ne $(( 0xE3 )) ]; then
    echo "Termux has root, but with its powers (capabilities) removed, so it can't be used." >&2
    echo "In KernelSU or ReSukiSU: open Superuser, choose Termux, and give its profile full" >&2
    echo "capabilities. The wording depends on your version. Then run this again." >&2
    echo "Anything running in Termux could then control the whole phone." >&2
    return 1
  fi
}
