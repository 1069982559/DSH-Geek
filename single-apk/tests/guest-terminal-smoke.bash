# Run with bash in the disposable combined app's foreground PTY, not adb shell.
# For adb input, encode this file with base64 -w0 and type:
# bash -c "$(echo BASE64_PAYLOAD|base64 -d)"
set -eu
umask 077
[[ -t 0 && -t 1 && $(id -u) -ge 10000 ]]
[[ $PREFIX == /data/data/com.termux/files/usr && $HOME == /data/data/com.termux/files/home ]]
[[ $(readlink /proc/$$/exe) == "$PREFIX/bin/bash" ]]
work=$(mktemp -d "$HOME/combined-smoke.XXXXXXXX")
printf 'Receipt: %s/receipt\n' "$work"
exec 3>"$work/receipt"
trap 'printf "result_rc=%s\n" "$?" >&3' EXIT
printf 'uid=%s\ncontext=%s\npty=%s\nprefix=%s\nbash=%s\n' "$(id -u)" "$(cat /proc/self/attr/current)" "$(tty)" "$PREFIX" "$BASH_VERSION" >&3
export DEBIAN_FRONTEND=noninteractive
apt-get -o APT::Update::Error-Mode=any update >"$work/update.log" 2>&1
printf 'apt_update_rc=0\n' >&3
apt-get -y install git >"$work/install.log" 2>&1
printf 'apt_install_git_rc=0\n' >&3
if ! git --version > /dev/null 2>"$work/initial-git.log"; then
    grep -Fq 'library "libcrypto.so.3" not found' "$work/initial-git.log"
    apt-get -y -o Dpkg::Options::=--force-confold dist-upgrade >"$work/upgrade.log" 2>&1
    printf 'bootstrap_upgrade_rc=0\n' >&3
fi
git --version >&3
repo=$(mktemp -d)
git -C "$repo" init --quiet
[[ $(git -C "$repo" rev-parse --is-inside-work-tree) == true ]]
[[ $(stat -c %u "$repo/.git") == "$(id -u)" ]]
printf 'git_init_rc=0\ninside_work_tree=true\ngit_dir_uid=%s\n' "$(id -u)" >&3
