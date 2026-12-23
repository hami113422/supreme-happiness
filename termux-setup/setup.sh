#!/data/data/com.termux/files/usr/bin/bash
# Phone coding setup for Termux. Run it in the plain Termux app on the phone.
# Needs no PC. Safe to run again: it skips what is already there.
# It never starts an SSH server and never asks for or stores a password or key.
# See README.md next to this file, or run: bash setup.sh --help

set -uo pipefail

UBUNTU_IMAGE="ubuntu:24.04"
CONTAINER="ubuntu"
MARKER="managed-by: termux-setup"
PROJECTS="$HOME/projects"
CONFIG_DIR="$HOME/.config/phone-coding"
LOG="$HOME/phone-setup.log"
# Not Ollama's usual 11434: another local AI tool, such as a Jarvis router, may own that.
OLLAMA_ADDR="127.0.0.1:11436"
OLLAMA_URL="http://$OLLAMA_ADDR"
PHONE_MODEL="jcode-phone"

ESSENTIAL_PKGS=(git proot-distro)
TOOL_PKGS=(gh python python-pip nodejs-lts make ripgrep fd jq tree zip unzip neovim tmux htop shellcheck)
LANGUAGE_PKGS=(clang cmake ninja pkg-config rust golang openjdk-21)

ASSUME_YES=0
OFFLINE=ask # ask | yes | no
MODEL=""
LANGUAGES=1
UPGRADE=1
DONE=()
PROBLEMS=()
STARTED_OLLAMA=""
WAKE_LOCK=0

usage() {
  cat <<'USAGE'
Phone coding setup for Termux

  bash setup.sh [options]

  --yes                Don't ask questions. Skips the offline model unless
                       you also pass --offline.
  --offline[=MODEL]    Also install the offline coding model. Without MODEL,
                       one is picked to fit the phone's memory.
  --no-offline         Don't install or ask about the offline model.
  --minimal            Skip the big compilers (C/C++, Rust, Go, Java).
  --skip-upgrade       Don't upgrade existing Termux packages first.
  --help               Show this text.
USAGE
}

say() { printf '%s\n' "$*"; }
step() { printf '\n==> %s\n' "$*"; }
ok() { printf '  ok: %s\n' "$*"; DONE+=("$*"); }
problem() { printf '  PROBLEM: %s\n' "$*"; PROBLEMS+=("$*"); }

stop() {
  printf '\nSTOPPED: %s\n' "$1"
  shift
  local line
  for line in "$@"; do printf '  %s\n' "$line"; done
  exit 1
}

# Turn the end of a failed command's output into a plain explanation.
explain() {
  local text
  text="$(tail -n 60 "$1" 2>/dev/null)"
  case "$text" in
    *"No space left"* | *"not enough free space"* | *"don't have enough free space"*)
      say "  Why: the phone is out of storage. Free some space, then run this again." ;;
    *"Could not get lock"* | *"dpkg frontend lock"*)
      say "  Why: another install is running in Termux. Close other Termux sessions, then run this again." ;;
    *"Could not resolve"* | *"Temporary failure"* | *"Network is unreachable"* | *"no such host"*)
      say "  Why: the phone could not reach the internet. Check Wi-Fi or data (and any VPN), then run this again." ;;
    *"429"* | *"too many requests"*)
      say "  Why: the download server is limiting requests. Wait an hour or change network, then run this again." ;;
    *"403"*)
      say "  Why: the download server refused the request. A VPN or an unsupported region can cause this." ;;
    *"Killed"* | *"exit code 137"* | *"signal 9"*)
      say "  Why: Android stopped it, usually for memory. Close other apps, keep Termux on screen, run this again." ;;
    *"Hash Sum mismatch"* | *"is not signed"* | *"Failed to fetch"* | *"unable to fetch"*)
      say "  Why: the Termux package mirror had a problem. Run 'termux-change-repo', pick another one, run this again." ;;
    *)
      say "  The last lines it printed are above. Running this script again is safe and often enough." ;;
  esac
}

# run "what it does" command...   Output goes to the log; the end is shown on failure.
run() {
  local what="$1" out rc
  shift
  out="$(mktemp)"
  printf '  %s ...\n' "$what"
  printf '\n### %s: %s\n' "$what" "$*" >>"$LOG"
  "$@" >"$out" 2>&1 </dev/null
  rc=$?
  cat "$out" >>"$LOG"
  if [ "$rc" -ne 0 ]; then
    printf '  failed (code %s). Last lines:\n' "$rc"
    tail -n 8 "$out" | sed 's/^/    | /'
    explain "$out"
  fi
  rm -f "$out"
  return "$rc"
}

ask_yes() {
  local answer
  [ -t 0 ] || return 1
  read -r -p "$1 [y/N] " answer || return 1
  case "$answer" in [yY] | [yY][eE][sS]) return 0 ;; *) return 1 ;; esac
}

free_mb() { df -Pk "$HOME" | awk 'NR==2 {print int($4 / 1024)}'; }
ram_mb() { awk '/^MemTotal:/ {print int($2 / 1024)}' /proc/meminfo; }

# ---------------------------------------------------------------- checks

check_phone() {
  step "Checking the phone"
  if [ -n "${PD_CONTAINER:-}" ] || [ "${container:-}" = "proot-distro" ]; then
    stop "this is the Ubuntu shell inside Termux, not plain Termux." \
      "Type 'exit' until the prompt is plain Termux again, then run this again."
  fi
  case "${PREFIX:-}" in
    */com.termux/files/usr) ;;
    *) stop "this isn't the Termux app." \
      "Open Termux on the phone and run it there." \
      "Kali/NetHunter shells and the PC won't work." ;;
  esac
  if [ "$(id -u)" -eq 0 ]; then
    stop "this is a root shell." \
      "Type 'exit' to get back to the normal Termux prompt, then run this again." \
      "Installing as root breaks Termux's file permissions. Root isn't needed."
  fi
  case "$(uname -m)" in
    aarch64 | x86_64) ;;
    *) stop "this needs a 64-bit phone and this one reports '$(uname -m)'." ;;
  esac
  case "${TERMUX_VERSION:-}${TERMUX_APK_RELEASE:-}" in
    *googleplay* | *GOOGLE_PLAY*)
      say "  Note: this is the Google Play Termux, which is experimental."
      say "  If packages fail, use the F-Droid or GitHub Termux instead." ;;
  esac

  local need=6000 free
  [ "$LANGUAGES" -eq 0 ] && need=3000
  free="$(free_mb)"
  if [ -e "$CONFIG_DIR/base-installed" ]; then need=500; fi
  if [ "$free" -lt "$need" ]; then
    stop "not enough free storage: ${free} MB free, about ${need} MB needed." \
      "Free some space, or add --minimal to skip the big compilers."
  fi
  if ! curl -sS -o /dev/null -m 20 https://claude.ai/ 2>>"$LOG"; then
    say "  Note: couldn't reach claude.ai. If the steps below fail, check the connection."
  fi
  say "  Free storage: ${free} MB. Memory: $(ram_mb) MB."
}

# ---------------------------------------------------------------- packages

APT_OPTS=(-y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold)

is_installed() {
  local status
  status="$(dpkg-query -W -f='${Status}' "$1" 2>/dev/null)"
  [ "$status" = "install ok installed" ]
}

install_pkgs() {
  local label="$1" p missing=() failed=()
  shift
  for p in "$@"; do
    is_installed "$p" || missing+=("$p")
  done
  if [ "${#missing[@]}" -eq 0 ]; then
    ok "$label (already installed)"
    return 0
  fi
  if run "Installing $label: ${missing[*]}" apt-get install "${APT_OPTS[@]}" "${missing[@]}"; then
    ok "$label"
    return 0
  fi
  # One bad package shouldn't cost the others.
  say "  Trying them one at a time."
  for p in "${missing[@]}"; do
    run "Installing $p" apt-get install "${APT_OPTS[@]}" "$p" || failed+=("$p")
  done
  if [ "${#failed[@]}" -eq 0 ]; then
    ok "$label"
    return 0
  fi
  problem "$label: could not install ${failed[*]}"
  return 1
}

install_tools() {
  step "Dev tools in Termux"
  export DEBIAN_FRONTEND=noninteractive
  # Finishes an install that was cut off earlier. Does nothing otherwise.
  run "Checking for unfinished installs" dpkg --configure -a --force-confdef --force-confold || true
  run "Refreshing the package list" pkg update -y \
    || stop "Termux couldn't refresh its package list." "Nothing else can be installed until that works."
  if [ "$UPGRADE" -eq 1 ]; then
    run "Upgrading existing packages (can take several minutes)" apt-get full-upgrade "${APT_OPTS[@]}" \
      || problem "some existing Termux packages did not upgrade"
  fi
  install_pkgs "essentials" "${ESSENTIAL_PKGS[@]}" \
    || stop "the essentials didn't install, so the rest can't work."
  install_pkgs "everyday tools" "${TOOL_PKGS[@]}"
  if [ "$LANGUAGES" -eq 1 ]; then
    install_pkgs "compilers" "${LANGUAGE_PKGS[@]}"
  fi
  mkdir -p "$PROJECTS" "$CONFIG_DIR"
  git config --global --get init.defaultBranch >/dev/null || git config --global init.defaultBranch main
}

# ---------------------------------------------------------------- Ubuntu and Claude Code

in_ubuntu() { proot-distro login --isolated "$CONTAINER" -- "$@"; }

ubuntu_setup_script() {
  cat <<'INNER'
set -u
export DEBIAN_FRONTEND=noninteractive PATH="/root/.local/bin:$PATH"
missing=""
for p in ca-certificates curl git ripgrep python3 build-essential; do
  [ "$(dpkg-query -W -f='${Status}' "$p" 2>/dev/null)" = "install ok installed" ] || missing="$missing $p"
done
if [ -n "$missing" ]; then
  apt-get update || exit 1
  # shellcheck disable=SC2086
  apt-get install -y $missing || exit 1
fi
mkdir -p /root/projects
if claude --version >/dev/null 2>&1; then echo "claude already installed"; exit 0; fi

if curl -fsSL https://claude.ai/install.sh -o /tmp/claude-install.sh; then
  bash /tmp/claude-install.sh
  rm -f /tmp/claude-install.sh
  if claude --version >/dev/null 2>&1; then exit 0; fi
fi
echo "The standard installer didn't work. Trying the same program from the npm registry."
# npm itself needs hundreds of Ubuntu packages, so fetch the one file it would.
python3 - <<'PY' || exit 1
import base64, hashlib, json, os, platform, shutil, tarfile, tempfile, urllib.request

arch = {"aarch64": "arm64", "x86_64": "x64"}[platform.machine()]
base = "https://registry.npmjs.org/@anthropic-ai/claude-code-linux-" + arch
dist = json.load(urllib.request.urlopen(base + "/latest", timeout=60))["dist"]
with tempfile.TemporaryFile() as f:
    with urllib.request.urlopen(dist["tarball"], timeout=60) as r:
        shutil.copyfileobj(r, f)
    f.seek(0)
    digest = hashlib.sha512()
    for block in iter(lambda: f.read(1 << 20), b""):
        digest.update(block)
    if "sha512-" + base64.b64encode(digest.digest()).decode() != dist["integrity"]:
        raise SystemExit("The download was damaged (checksum mismatch).")
    f.seek(0)
    os.makedirs("/root/.local/bin", exist_ok=True)
    target = "/root/.local/bin/claude"
    with tarfile.open(fileobj=f, mode="r:gz") as t, open(target + ".new", "wb") as out:
        shutil.copyfileobj(t.extractfile("package/claude"), out)
    os.chmod(target + ".new", 0o755)
    os.replace(target + ".new", target)
PY
claude --version
INNER
}

install_claude() {
  step "Claude Code (in an Ubuntu environment inside Termux)"
  if ! in_ubuntu true >>"$LOG" 2>&1 </dev/null; then
    if ! run "Installing Ubuntu" proot-distro install --name "$CONTAINER" "$UBUNTU_IMAGE"; then
      problem "Ubuntu didn't install, so Claude Code couldn't be installed"
      say "  If it says leftovers exist, run: proot-distro remove $CONTAINER"
      say "  That deletes everything in that Ubuntu, so check it first if you use it."
      return 1
    fi
  fi
  if ! run "Installing Claude Code (several minutes, no progress shown)" \
    in_ubuntu bash -c "$(ubuntu_setup_script)"; then
    problem "Claude Code didn't install"
    return 1
  fi
  local version
  version="$(in_ubuntu bash -lc 'PATH="/root/.local/bin:$PATH" claude --version' 2>>"$LOG" </dev/null | tail -n 1)"
  ok "Claude Code ${version:-(version unknown)}"
  write_file "$PREFIX/bin/jcode" 755 launcher_claude
}

# write_file PATH MODE FUNCTION   Never overwrites a file this script didn't make.
write_file() {
  local path="$1" mode="$2" fn="$3"
  if [ -e "$path" ] && ! grep -qF "$MARKER" "$path"; then
    local backup
    backup="$path.before-phone-setup.$(date +%s)"
    mv "$path" "$backup" || { problem "couldn't replace $path"; return 1; }
    say "  Kept your existing $(basename "$path") as $backup"
  fi
  if "$fn" >"$path.new" && chmod "$mode" "$path.new" && mv "$path.new" "$path"; then
    ok "$(basename "$path")"
  else
    problem "couldn't write $path"
    return 1
  fi
}

launcher_claude() {
  cat <<'LAUNCHER'
#!/data/data/com.termux/files/usr/bin/bash
# managed-by: termux-setup
# jcode [project] [claude options]   Claude Code in ~/projects/<project>.
# Runs in Ubuntu without access to /sdcard or the rest of Termux's home.
set -eu
project="${1:-scratch}"
[ "$#" -gt 0 ] && shift
case "$project" in
  -h | --help) echo "Usage: jcode [project] [claude options]   e.g. jcode myapp"; exit 0 ;;
  [!A-Za-z0-9]* | *[!A-Za-z0-9._-]*)
    echo "Project names can use letters, numbers, dot, dash and underscore." >&2; exit 2 ;;
esac
mkdir -p "$HOME/projects/$project"
[ -d "$HOME/projects/$project/.git" ] || git init -q "$HOME/projects/$project"
exec proot-distro login --isolated --bind "$HOME/projects:/root/projects" ubuntu -- \
  bash -c 'export PATH="/root/.local/bin:$PATH"; cd "/root/projects/$1" && shift && exec claude "$@"' \
  jcode "$project" "$@"
LAUNCHER
}

# ---------------------------------------------------------------- offline model

pick_model() {
  local ram
  ram="$(ram_mb)"
  if [ "$ram" -ge 11000 ]; then
    echo "qwen3.5:4b"
  elif [ "$ram" -ge 7000 ]; then
    echo "qwen3.5:2b"
  else
    echo "qwen3.5:0.8b"
  fi
}

model_size() {
  case "$1" in
    qwen3.5:4b) echo "about 3.4 GB" ;;
    qwen3.5:2b) echo "about 2.7 GB" ;;
    qwen3.5:0.8b) echo "about 1.3 GB" ;;
    *) echo "size unknown" ;;
  esac
}

ollama_up() { curl -fsS -m 3 "$OLLAMA_URL/api/version" >/dev/null 2>&1; }

start_ollama() {
  ollama_up && return 0
  # Only this phone can reach it: it listens on 127.0.0.1.
  export OLLAMA_HOST="$OLLAMA_ADDR"
  nohup ollama serve >>"$LOG" 2>&1 </dev/null &
  STARTED_OLLAMA=$!
  local _
  for _ in $(seq 1 30); do
    ollama_up && return 0
    kill -0 "$STARTED_OLLAMA" 2>/dev/null || break
    sleep 1
  done
  return 1
}

stop_ollama() {
  [ -n "$STARTED_OLLAMA" ] && kill "$STARTED_OLLAMA" 2>/dev/null
  STARTED_OLLAMA=""
}
on_exit() {
  stop_ollama
  if [ "$WAKE_LOCK" -eq 1 ]; then termux-wake-unlock >/dev/null 2>&1 & fi
}
trap on_exit EXIT
trap 'echo; echo "Interrupted. Run it again to carry on."; exit 130' INT TERM HUP

install_offline() {
  step "Offline coding model (optional)"
  if [ "$OFFLINE" = no ]; then say "  Skipped."; return 0; fi
  # Already chosen on an earlier run: keep it up to date without asking again.
  if [ "$OFFLINE" = ask ] && [ -s "$CONFIG_DIR/offline-model" ]; then OFFLINE=yes; fi
  if [ -z "$MODEL" ] && [ -s "$CONFIG_DIR/offline-model" ]; then
    MODEL="$(cat "$CONFIG_DIR/offline-model")"
  fi
  [ -n "$MODEL" ] || MODEL="$(pick_model)"
  local size
  size="$(model_size "$MODEL")"
  if [ "$OFFLINE" = ask ]; then
    say "  This answers coding questions with no internet and no Claude account."
    say "  It is much slower and much less capable than Claude."
    say "  Download: $MODEL, $size. Use Wi-Fi if your data is limited."
    if [ "$ASSUME_YES" -eq 1 ] || ! ask_yes "  Install it?"; then
      say "  Skipped. To add it later, run this again with --offline"
      return 0
    fi
  fi

  install_pkgs "offline tools" ollama opencode || return 1
  if ! start_ollama; then
    tail -n 5 "$LOG" | sed 's/^/    | /'
    problem "the offline model program (Ollama) didn't start"
    return 1
  fi
  if ollama show "$MODEL" >/dev/null 2>&1; then
    ok "model $MODEL (already downloaded)"
  else
    if [ "$(free_mb)" -lt 5000 ]; then
      problem "not enough storage for the offline model (about 5000 MB needed)"
      return 1
    fi
    say "  Downloading $MODEL ($size). If it's cut off, run this again and it resumes."
    if ! ollama pull "$MODEL"; then
      problem "the model $MODEL didn't download (run this again to resume)"
      return 1
    fi
    ok "model $MODEL"
  fi
  mkdir -p "$CONFIG_DIR"
  phone_modelfile >"$CONFIG_DIR/Modelfile"
  if ! run "Fitting the model to this phone" ollama create "$PHONE_MODEL" -f "$CONFIG_DIR/Modelfile"; then
    problem "couldn't fit the model to this phone"
    return 1
  fi
  printf '%s\n' "$MODEL" >"$CONFIG_DIR/offline-model"
  write_file "$CONFIG_DIR/opencode.jsonc" 644 opencode_config
  write_file "$PREFIX/bin/jcode-offline" 755 launcher_offline
}

# The same model with limits a phone can take. It shares the download, so it uses
# no extra storage. A long context ran a 4B model out of memory on a Pixel, and
# five threads ran far faster there than the default.
phone_modelfile() {
  local threads
  threads=$(($(nproc) - 2))
  [ "$threads" -gt 5 ] && threads=5
  [ "$threads" -lt 1 ] && threads=1
  printf 'FROM %s\nPARAMETER num_ctx 8192\nPARAMETER num_thread %s\n' "$MODEL" "$threads"
}

# Every token here is read slowly before the first reply, so this keeps OpenCode's
# prompt to about a sixth of its normal size: a short system prompt, three file tools,
# and no title request. Timeouts are off because a slow reply isn't a failed one.
opencode_config() {
  cat <<CONFIG
// managed-by: termux-setup
{
  "\$schema": "https://opencode.ai/config.json",
  "model": "phone/coder",
  "default_agent": "phone",
  "update": "disable",
  "share": "disabled",
  "automations": false,
  "agents": {
    "title": { "disabled": true },
    "phone": {
      "mode": "primary",
      "system": "You are a coding assistant. Work in the current folder with the tools. Read a file before you change it. Make the smallest change that does the task, then reply with one short sentence.",
      "permissions": [
        { "action": "*", "resource": "*", "effect": "deny" },
        { "action": "read", "resource": "*", "effect": "allow" },
        { "action": "edit", "resource": "*", "effect": "allow" },
        { "action": "external_directory", "resource": "*", "effect": "ask" }
      ]
    }
  },
  "providers": {
    "phone": {
      "name": "On this phone",
      "package": "@opencode/ai/providers/openai-compatible",
      "settings": {
        "baseURL": "$OLLAMA_URL/v1",
        "apiKey": "not-needed",
        "headerTimeout": false,
        "chunkTimeout": false
      },
      "models": {
        "coder": {
          "modelID": "$PHONE_MODEL",
          "body": { "reasoning_effort": "none" },
          "capabilities": { "tools": true, "input": ["text"], "output": ["text"] },
          "limit": { "context": 8192, "output": 2048 }
        }
      }
    }
  }
}
CONFIG
}

launcher_offline() {
  cat <<'LAUNCHER'
#!/data/data/com.termux/files/usr/bin/bash
# managed-by: termux-setup
# jcode-offline ["question"]                Ask the model on this phone, or chat with it.
# jcode-offline --agent project ["task"]    Experimental: let it edit files. Very slow.
set -u
config="$HOME/.config/phone-coding"
addr="127.0.0.1:11436" # only this phone can reach it
usage() {
  echo 'jcode-offline                          chat with the model on this phone'
  echo 'jcode-offline "question"               one answer'
  echo 'jcode-offline --agent project ["task"] experimental and very slow: edits files in ~/projects/project'
}
mode=chat
case "${1:-}" in
  -h | --help) usage; exit 0 ;;
  --chat) shift ;;
  --agent)
    mode=agent
    project="${2:-}"
    case "$project" in
      "") usage >&2; exit 2 ;;
      [!A-Za-z0-9]* | *[!A-Za-z0-9._-]*)
        echo "Project names can use letters, numbers, dot, dash and underscore." >&2; exit 2 ;;
    esac
    shift 2 ;;
  -*) usage >&2; exit 2 ;;
esac
[ -s "$config/offline-model" ] || { echo "No offline model. Run: bash ~/phone-setup.sh --offline" >&2; exit 1; }

started=""
cleanup() { [ -n "$started" ] && kill "$started" 2>/dev/null; }
trap cleanup EXIT
up() { curl -fsS -m 3 "http://$addr/api/version" >/dev/null 2>&1; }
export OLLAMA_HOST="$addr"
if ! up; then
  # One model and one request at a time, to stay within the phone's memory.
  OLLAMA_NUM_PARALLEL=1 OLLAMA_MAX_LOADED_MODELS=1 \
    nohup ollama serve >"$config/ollama.log" 2>&1 </dev/null &
  started=$!
  for _ in $(seq 1 30); do up && break; sleep 1; done
  up || { echo "The model program didn't start. See $config/ollama.log" >&2; exit 1; }
fi

if [ "$mode" = chat ]; then
  if [ "$#" -gt 0 ]; then
    # Ollama waits for stdin to close, which would hang when it's an open pipe.
    ollama run --think=false jcode-phone -- "$*" </dev/null
  else
    ollama run --think=false jcode-phone
  fi
  exit
fi
mkdir -p "$HOME/projects/$project"
cd "$HOME/projects/$project" || exit 1
[ -d .git ] || git init -q
export OPENCODE_CONFIG="$config/opencode.jsonc" OPENCODE_DISABLE_MODELS_FETCH=1
echo "Expect a few minutes before the first reply."
if [ "$#" -gt 0 ]; then
  opencode run --standalone --model phone/coder "$*"
else
  opencode --standalone
fi
LAUNCHER
}

# ---------------------------------------------------------------- main

parse_args() {
  while [ "$#" -gt 0 ]; do
    case "$1" in
      --yes | -y) ASSUME_YES=1 ;;
      --offline) OFFLINE=yes ;;
      --offline=*)
        OFFLINE=yes
        MODEL="${1#*=}"
        case "$MODEL" in
          "" | [!A-Za-z0-9]* | *[!A-Za-z0-9._:/-]*) say "That isn't a model name: '$MODEL'" >&2; exit 2 ;;
        esac ;;
      --no-offline) OFFLINE=no ;;
      --minimal) LANGUAGES=0 ;;
      --skip-upgrade) UPGRADE=0 ;;
      --help | -h) usage; exit 0 ;;
      *) say "Unknown option: $1" >&2; usage >&2; exit 2 ;;
    esac
    shift
  done
}

summary() {
  local item
  step "Result"
  for item in "${DONE[@]}"; do say "  ok       $item"; done
  for item in "${PROBLEMS[@]}"; do say "  PROBLEM  $item"; done
  say ""
  if [ "${#PROBLEMS[@]}" -gt 0 ]; then
    say "Not everything worked. Run the same command again; it only redoes what's missing."
    say "Full log: $LOG"
    return 1
  fi
  mkdir -p "$CONFIG_DIR"
  touch "$CONFIG_DIR/base-installed"
  say "ALL DONE."
  say "  jcode myapp           Claude Code in ~/projects/myapp (sign in the first time)"
  if [ -x "$PREFIX/bin/jcode-offline" ]; then
    say "  jcode-offline         Ask the model on this phone, no internet needed"
  fi
}

main() {
  parse_args "$@"
  check_phone
  printf '\n===== phone setup %s =====\n' "$(date)" >>"$LOG"
  # Keeps Android from pausing the install when the screen turns off.
  if command -v termux-wake-lock >/dev/null; then
    WAKE_LOCK=1
    termux-wake-lock >/dev/null 2>&1 &
  fi
  install_tools
  install_claude
  install_offline
  summary
}

main "$@"
