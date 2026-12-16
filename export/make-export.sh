#!/usr/bin/env bash
set -eu
root=$(cd "$(dirname "$0")/.." && pwd -P)
dest=$root/dsh-geek
rev=$(cat "$root/export/upstream-revision")
mkdir -- "$dest" || { printf '%s\n' 'Use a fresh private checkout without dsh-geek.' >&2; exit 1; }
git -C "$dest" init --quiet
git -C "$dest" fetch --no-tags --depth=1 "${UPSTREAM_SOURCE:?Set UPSTREAM_SOURCE to the frontend baseline repository}" "$rev"
test "$(git -C "$dest" rev-parse FETCH_HEAD)" = "$rev"
git -C "$dest" checkout --quiet --detach "$rev"
git -C "$dest" apply --index "$root/export/geek.patch"
