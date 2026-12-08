#!/usr/bin/env bash
set -eu
root=$(cd "$(dirname "$0")/.." && pwd -P)
dest=$root/dsh-go
rev=$(cat "$root/export/upstream-revision")
mkdir -- "$dest" || { printf '%s\n' 'Use a fresh private checkout without dsh-go.' >&2; exit 1; }
git -C "$dest" init --quiet
git -C "$dest" fetch --no-tags --depth=1 "${UPSTREAM_SOURCE:-https://github.com/ccch1mneyyy/dsh-Go.git}" "$rev"
test "$(git -C "$dest" rev-parse FETCH_HEAD)" = "$rev"
git -C "$dest" checkout --quiet --detach "$rev"
git -C "$dest" apply --index "$root/export/geek.patch"
