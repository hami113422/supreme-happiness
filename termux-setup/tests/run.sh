#!/usr/bin/env bash
# Needs Docker. Lints everything, then runs the checks in a real Termux userland.
set -euo pipefail
cd "$(dirname "$0")/.."
lint() { docker run --rm -i koalaman/shellcheck:stable "$@"; }
for f in setup.sh tests/run.sh tests/in-termux.sh; do lint -s bash - <"$f"; done
# The files setup.sh writes are embedded in it, so lint those too.
embedded() { awk -v start="<<'$1'" -v end="$1" -v n="$2" \
  '$0 == end {on = 0} on && c == n {print} index($0, start) {on = 1; c++}' setup.sh; }
embedded LAUNCHER 1 | lint -s bash -
embedded LAUNCHER 2 | lint -s bash -
embedded INNER 1 | lint -s bash -
echo "shellcheck clean"
docker run --rm --network none -v "$PWD:/work:ro" termux/termux-docker:x86_64 bash /work/tests/in-termux.sh
