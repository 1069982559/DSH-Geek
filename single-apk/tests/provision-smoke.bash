# Tests installer control flow without running APT or writing to the live prefix.
set -euo pipefail
root=$(dirname "$(realpath "$0")")/..
stage=$(mktemp -d "${TMPDIR:-/tmp}/dsh-provision-smoke.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT

cc -std=c11 -Wall -Wextra -Werror "$root/provision/supervisor.c" -o "$stage/supervisor"
bash_bin=$(command -v bash)
parent=$BASHPID
rc=0
"$stage/supervisor" "$parent" "$stage/lock" "$bash_bin" -c 'exit 42' || rc=$?
[[ $rc == 42 ]]
"$stage/supervisor" "$parent" "$stage/lock" "$bash_bin" -c '
    bash -c '\''trap "" TERM; echo "$BASHPID" > "$1"; exec sleep 60'\'' _ "$1" &
    wait
' _ "$stage/started" &
installer=$!
for ((i=0; i<100; i++)); do
    [[ ! -s $stage/started ]] || break
    sleep 0.05
done
worker=$(<"$stage/started")
[[ $worker =~ ^[1-9][0-9]*$ ]]
rc=0
"$stage/supervisor" "$parent" "$stage/lock" "$bash_bin" -c 'exit 0' || rc=$?
[[ $rc == 73 ]]
kill -TERM "$installer"
rc=0
wait "$installer" || rc=$?
[[ $rc == 143 ]]
for ((i=0; i<40; i++)); do
    state=$(<"/proc/$worker/stat") || break
    [[ $state != *') Z '* ]] || break
    sleep 0.05
done 2>/dev/null
[[ ! -e /proc/$worker/stat || $state == *') Z '* ]]
"$stage/supervisor" "$parent" "$stage/lock" "$bash_bin" -c 'exit 0'

original_prefix=${PREFIX:-}
export HOME=$stage/home PREFIX=$stage/prefix TMPDIR=$stage/tmp
mkdir -p "$HOME" "$PREFIX/lib" "$TMPDIR"
id() { printf '12345\n'; }
apt-get() {
    printf '%s\n' "$*" >> "$HOME/apt-attempts"
    return 100
}
export -f id apt-get
for ((i=0; i<2; i++)); do
    rc=0
    bash "$root/provision/install.bash" > "$stage/phases" || rc=$?
    [[ $rc == 100 && $(<"$stage/phases") == repository && ! -e $PREFIX/lib/dsh-termux ]]
    [[ -z $(compgen -G "$TMPDIR/dsh-provision.*") ]]
done
mapfile -t attempts < "$HOME/apt-attempts"
[[ ${#attempts[@]} == 2 && ${attempts[0]} == *'APT::Update::Error-Mode=any'* && ${attempts[0]} == *' update' ]]
mkdir "$PREFIX/lib/dsh-termux"
bash "$root/provision/install.bash" > "$stage/phases"
[[ ! -s $stage/phases && $(wc -l < "$HOME/apt-attempts") == 2 ]]
printf '%s\n' 'supervisor exit/lock/cancel/retry; installer repository failure/retry and existing-package no-op: PASS'

if [[ ${1:-} == --live-artifacts ]]; then
    # Exercise the actual downloads and installed Node under an isolated prefix.
    # This deliberately does not update the test machine's APT installation.
    rmdir "$PREFIX/lib/dsh-termux"
    mkdir "$PREFIX/bin"
    ln -s "$original_prefix/bin/true" "$PREFIX/bin/true"
    apt-get() { :; }
    dpkg() { [[ $* == --audit ]]; }
    export -f apt-get dpkg
    bash "$root/provision/install.bash" > "$stage/phases"
    [[ $(<"$stage/phases") == $'repository\npackage upgrade\nruntime packages\nartifacts\nandroid patches\nruntime check\npublish\ncomplete' ]]
    [[ -f $PREFIX/lib/dsh-termux/lib/bin.js && -z $(compgen -G "$TMPDIR/dsh-provision.*") ]]
    printf '%s\n' 'live DSH downloads, checksum checks, CLI and atomic publish: PASS'
fi
