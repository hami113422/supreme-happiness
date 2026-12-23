#!/data/data/com.termux/files/usr/bin/bash
# Runs inside the termux/termux-docker image (see run.sh). The shell, coreutils
# and paths are real Termux; package installs, Ubuntu and the model are stand-ins.
# shellcheck disable=SC2016  # stand-in scripts are written literally
set -u
SETUP=/work/setup.sh
S="$HOME/state"
BIN="$HOME/stubs"
FAILS=0

stub() { { echo "#!$PREFIX/bin/bash"; cat; } >"$BIN/$1"; chmod +x "$BIN/$1"; }

reset() {
  rm -rf "$S" "$BIN" "$HOME/projects" "$HOME/.config" "$HOME/.gitconfig" "$HOME/phone-setup.log"
  rm -f "$PREFIX"/bin/jcode*
  mkdir -p "$S" "$BIN"
  export S PATH="$BIN:$PREFIX/bin"
  stub dpkg <<<'exit 0'
  stub pkg <<<'echo "pkg $*" >>"$S/calls"; [ ! -e "$S/no-net" ] || { echo "Could not resolve host"; exit 1; }'
  stub dpkg-query <<<'for a; do :; done; [ -e "$S/pkg-$a" ] && printf "install ok installed"'
  stub apt-get <<'E'
echo "apt-get $*" >>"$S/calls"
[ "$1" = install ] || exit 0
shift
bad="$(cat "$S/bad-pkg" 2>/dev/null)"
for a; do [ "$a" = "$bad" ] && { echo "E: No space left on device"; exit 100; }; done
for a; do case "$a" in -* | Dpkg*) ;; *) touch "$S/pkg-$a" ;; esac; done
E
  stub proot-distro <<'E'
echo "proot-distro $*" >>"$S/calls"
case "$1" in
  install) touch "$S/ubuntu" ;;
  login)
    [ -e "$S/ubuntu" ] || exit 1
    while [ "$1" != -- ]; do shift; done; shift
    case "$*" in
      *"apt-get update"*) [ ! -e "$S/no-claude" ] || { echo "HTTP 403"; exit 1; } ;;
      *version*) echo "2.1.0 (Claude Code)" ;;
      *"exec claude"*) shift 4; printf '[%s]' "$@" >"$S/claude-args" ;;
    esac ;;
esac
E
  stub ollama <<'E'
echo "ollama $* host=${OLLAMA_HOST:-}" >>"$S/calls"
case "$1" in
  serve) touch "$S/up"; trap 'rm -f "$S/up"; exit' TERM; while :; do sleep 0.2; done ;;
  show) [ -e "$S/model" ] ;;
  run) cat >/dev/null ;; # like the real one, waits for stdin to close
  pull) [ ! -e "$S/bad-pull" ] && touch "$S/model" ;;
esac
E
  stub curl <<<'case "$*" in *11436*) [ -e "$S/up" ] ;; *) exit 0 ;; esac'
  stub opencode <<<'printf "[%s]" "$@" >"$S/opencode-args"; pwd >"$S/opencode-pwd"'
  stub git <<'E'
echo "git $*" >>"$S/calls"
[ "$1" = init ] && { for a; do :; done; [ "$a" = -q ] && a=.; mkdir -p "$a/.git"; }
exit 0
E
}

check() {
  local name="$1"; shift
  if "$@"; then echo "pass  $name"; else echo "FAIL  $name"; FAILS=$((FAILS + 1)); fi
}
has() { grep -qF -- "$2" "$1"; }
hasnt() { ! grep -qF -- "$2" "$1"; }
no_call() { ! grep -q -- "^$1" "$S/calls"; }
setup() { bash "$SETUP" "$@" >"$S/out" 2>&1 </dev/null; RC=$?; }
no_server_left() { sleep 0.5; [ ! -e "$S/up" ]; }

reset; setup --yes
check "clean install succeeds" [ "$RC" -eq 0 ]
check "says ALL DONE" has "$S/out" "ALL DONE"
check "jcode installed" [ -x "$PREFIX/bin/jcode" ]
check "--yes alone leaves the model out" hasnt "$S/calls" "ollama"
check "never touches ssh" hasnt "$S/calls" "ssh"

: >"$S/calls"; setup --yes
check "second run succeeds" [ "$RC" -eq 0 ]
check "second run installs no packages" no_call "apt-get install"
check "second run keeps Ubuntu" no_call "proot-distro install"

setup --yes --offline
check "offline install succeeds" [ "$RC" -eq 0 ]
check "model server is private to the phone" has "$S/calls" "serve host=127.0.0.1:11436"
check "model server stopped afterwards" no_server_left
: >"$S/calls"; setup --yes --offline
check "model isn't downloaded twice" no_call "ollama pull"

jcode myapp -p 'say "hi" & $HOME' >/dev/null
check "jcode passes arguments intact" has "$S/claude-args" '[myapp][-p][say "hi" & $HOME]'
check "jcode uses the isolated Ubuntu" has "$S/calls" "login --isolated --bind $HOME/projects:/root/projects"
check "jcode rejects path tricks" eval '! jcode ../x >/dev/null 2>&1 && ! jcode .. >/dev/null 2>&1'
check "model is limited to fit a phone" eval 'grep -qx "PARAMETER num_ctx 8192" "$HOME/.config/phone-coding/Modelfile" && grep -qxE "PARAMETER num_thread [1-5]" "$HOME/.config/phone-coding/Modelfile"'
: >"$S/calls"; setup --yes
check "a later plain run keeps the model up to date" has "$S/calls" "ollama create jcode-phone"
: >"$S/calls"; jcode-offline write a function >/dev/null
check "jcode-offline asks the model by default" has "$S/calls" "ollama run --think=false jcode-phone -- write a function host=127.0.0.1:11436"
: >"$S/calls"; jcode-offline --chat "hi" >/dev/null
check "jcode-offline --chat still works" has "$S/calls" "jcode-phone -- hi"
check "a question doesn't wait on an open pipe" eval 'sleep 6 | timeout 4 "$PREFIX/bin/jcode-offline" hi >/dev/null'
check "asking a question doesn't start the agent" [ ! -e "$S/opencode-args" ]
check "--agent needs a safe project name" eval '! jcode-offline --agent ../x >/dev/null 2>&1 && ! jcode-offline --agent >/dev/null 2>&1'
jcode-offline --agent myapp "add a test" >/dev/null
check "--agent runs the task" has "$S/opencode-args" "[run][--standalone][--model][phone/coder][add a test]"
check "--agent works in the project" has "$S/opencode-pwd" "$HOME/projects/myapp"
check "jcode-offline stops its server" no_server_left

reset; echo rust >"$S/bad-pkg"; setup --yes
check "one bad package is reported" has "$S/out" "PROBLEM  compilers: could not install rust"
check "reason is in plain words" has "$S/out" "out of storage"
check "other packages still install" [ -e "$S/pkg-golang" ]
check "a problem gives a failing exit code" [ "$RC" -eq 1 ]

reset; touch "$S/no-net"; setup --yes
check "no internet stops with the reason" eval '[ $RC -eq 1 ] && has "$S/out" "could not reach the internet"'

reset; touch "$S/no-claude"; setup --yes
check "failed Claude install is reported" has "$S/out" "PROBLEM  Claude Code didn't install"
check "no jcode when Claude is missing" [ ! -e "$PREFIX/bin/jcode" ]

reset; touch "$S/bad-pull"; setup --yes --offline
check "failed model download is reported" has "$S/out" "didn't download"

reset; echo "mine" >"$PREFIX/bin/jcode"; setup --yes
check "an existing jcode is kept as a backup" eval 'grep -qx mine "$PREFIX"/bin/jcode.before-phone-setup.*'

reset; PD_CONTAINER=ubuntu setup --yes
check "refuses inside Ubuntu" has "$S/out" "Ubuntu shell inside Termux"
PREFIX_SAVED="$PREFIX"; PREFIX=/usr setup --yes; PREFIX="$PREFIX_SAVED"
check "refuses outside Termux" has "$S/out" "this isn't the Termux app"
stub id <<<'echo 0'; setup --yes
check "refuses as root" has "$S/out" "root shell"
rm "$BIN/id"; setup --bogus
check "unknown option is an error" [ "$RC" -eq 2 ]
setup '--offline=a;b'
check "bad model name is an error" [ "$RC" -eq 2 ]

echo; echo "$FAILS failed"
[ "$FAILS" -eq 0 ]
