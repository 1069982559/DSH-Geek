#!/usr/bin/env bash
# Extract distro-authenticated host tools under this build, not into the server OS.
set -euo pipefail
umask 077
mkdir -p downloads cross-tools
for pkg in qemu-user libc6-amd64-cross libstdc++6-amd64-cross libgcc-s1-amd64-cross; do
    version=$(apt-cache policy "$pkg" | awk '/Candidate:/ {print $2}')
    record=$(apt-cache show "$pkg=$version")
    rel=$(awk '/^Filename:/ {print $2;exit}' <<< "$record")
    sha=$(awk '/^SHA256:/ {print $2;exit}' <<< "$record")
    [[ $rel == pool/main/* && $sha =~ ^[a-f0-9]{64}$ ]]
    file=$PWD/downloads/${rel##*/}
    if ! [[ -s $file ]]; then
        for mirror in https://mirrors.tuna.tsinghua.edu.cn/debian https://deb.debian.org/debian; do
            if curl -q --noproxy '*' -fLsS --proto '=https' --proto-redir '=https' --connect-timeout 10 --max-time 180 "$mirror/$rel" -o "$file.part" && printf '%s  %s\n' "$sha" "$file.part" | sha256sum -c -; then
                mv "$file.part" "$file"; break
            fi
        done
    fi
    printf '%s  %s\n' "$sha" "$file" | sha256sum -c -
    dpkg-deb -x "$file" cross-tools
done
sysroot=$PWD/cross-tools/usr/x86_64-linux-gnu
if ! [[ -e $sysroot/lib64/ld-linux-x86-64.so.2 ]]; then
    mkdir -p "$sysroot/lib64"
    ln -sfn ../lib/ld-linux-x86-64.so.2 "$sysroot/lib64/ld-linux-x86-64.so.2"
fi
export PATH="$PWD/cross-tools/usr/bin:$PATH" X64_SYSROOT="$sysroot"
export QEMU_SET_ENV=LD_LIBRARY_PATH=/lib
exec bash rk-compile.sh x64-aot
