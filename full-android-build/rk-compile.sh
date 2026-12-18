#!/usr/bin/env bash
# Run with bash in a private build directory. No SDK install, pub, Gradle or SSH.
# kernel: Linux ARM64 -> out/app.dill; phone-aot or x64-aot: out/app.dill -> out/libapp.so.
set -euo pipefail
umask 077
export LC_ALL=C
die() { printf '%s\n' "$*" >&2; exit 1; }

mode=${1:-kernel}
[[ $# -le 1 ]] || die 'Usage: bash rk-compile.sh [kernel|phone-aot|x64-aot]'
heap=${HEAP_MB:-6144}
[[ $heap =~ ^[0-9]{4}$ ]] && (( 10#$heap >= 6144 && 10#$heap <= 8192 )) || die 'HEAP_MB must be 6144..8192.'
engine=4d35714800b9266b6693a58e1225ecd7e9e45ed7
base=flutter_infra_release/flutter/$engine
sdk_sha=9a6920b2da35b060fe3cbc6fd003a6266bd4604bbd79e336596e438d6d38f59f
x64_sha=6223eac23b0d02457644edf54344d50d1d6b5148958347ef14688bc4a915ee18
platform_sha=486c68548ae6924145a12207ef5bb0ce1208a04c9c6ac3e6fb1b69b9f1f1507a
phone_sha=581ca903ed5796c0a7761aa971ad88e5d67604fbd38f8d4e27bb4c82dc74a83a
vm_id=6b959e9909a17b8e29b0663a6d99e646
src=$PWD/src
out=$PWD/out
cache=$PWD/downloads
mkdir -p "$out"
work=$(mktemp -d "$out/.rk-compile.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
check() { printf '%s  %s\n' "$1" "$2" | sha256sum --check --status; }

fetch() {
    local path=$1 hash=$2 dest=$3 host
    if [[ -f $dest ]]; then
        check "$hash" "$dest" || die "Bad cached SHA-256: $dest"
        return
    fi
    mkdir -p "$cache"
    for host in storage.flutter-io.cn storage.googleapis.com; do
        if curl -q --noproxy '*' -fLsS --proto '=https' --proto-redir '=https' --retry 2 --connect-timeout 20 --max-time 240 \
            -o "$work/download" "https://$host/$base/$path" && check "$hash" "$work/download"; then
            mv "$work/download" "$dest"
            return
        fi
    done
    die "Unable to fetch verified $path"
}

case $mode in
kernel)
    [[ $(uname -sm) == 'Linux aarch64' && -x /lib/ld-linux-aarch64.so.1 ]] || die 'Kernel stage requires GNU/Linux ARM64 (glibc).'
    [[ ! -e $out/app.dill && ! -e $out/libapp.so ]] || die 'Use a fresh output directory for a new kernel.'
    platform=$src/platform_strong.dill
    [[ -f $platform ]] || platform=$src/flutter_patched_sdk_product/platform_strong.dill
    check "$platform_sha" "$platform" || die 'Missing or incorrect Flutter product platform.'
    config=$src/.dart_tool/package_config.json
    # Resolve the same package entrypoint the compiler sees, not an adjacent demo.
    registrant=$(python3 - "$config" <<'PY'
import hashlib, json, sys
from pathlib import Path
from urllib.parse import unquote, urljoin, urlsplit

config = Path(sys.argv[1])
app, = (p for p in json.loads(config.read_bytes())['packages'] if p['name'] == 'dsh_app')
root = urljoin(config.as_uri(), app['rootUri']).rstrip('/') + '/'
uri = urlsplit(urljoin(root, app['packageUri'].rstrip('/') + '/main.dart'))
if uri.scheme != 'file' or uri.netloc or hashlib.sha256(Path(unquote(uri.path)).read_bytes()).hexdigest() != '1b557237237e7b5e268afc99fe0118e44c511be63f2e0ce4338f3b099cf3c510':
    sys.exit('package:dsh_app/main.dart does not match the original build input')
print((config.parent / 'flutter_build/dart_plugin_registrant.dart').resolve(strict=True).as_uri())
PY
    )
    zip=$cache/rk-compiler-dart-sdk-linux-arm64.zip
    fetch dart-sdk-linux-arm64.zip "$sdk_sha" "$zip"
    unzip -q "$zip" dart-sdk/bin/dartaotruntime dart-sdk/bin/snapshots/frontend_server_aot.dart.snapshot -d "$work"
    bin=$work/dart-sdk/bin
    "$bin/dartaotruntime" "--old_gen_heap_size=$heap" "$bin/snapshots/frontend_server_aot.dart.snapshot" \
        --sdk-root "${platform%/*}/" --platform platform_strong.dill --target=flutter --target-os android \
        --aot --tfa --link-platform -Ddart.vm.profile=false -Ddart.vm.product=true -DDSH_GEEK_BUILD=1 -DDSH_APP_VERSION=${DSH_APP_VERSION:-0.1.5+75} \
        --delete-tostring-package-uri=dart:ui --delete-tostring-package-uri=package:flutter \
        --packages "$config" --source "$registrant" --source package:flutter/src/dart_plugin_registrant.dart \
        "-Dflutter.dart_plugin_registrant=$registrant" --no-print-incremental-dependencies --verbosity=error \
        --output-dill "$work/app.dill" package:dsh_app/main.dart | tee "$work/frontend.log"
    # The frontend protocol can report compiler errors separately from the exit status.
    awk -v file="$work/app.dill" '$1 == "result" {key=$2} END {exit !(key && $0 == key " " file " 0")}' "$work/frontend.log" || die 'Frontend did not report a successful kernel.'
    [[ -s $work/app.dill ]] || die 'Empty kernel.'
    mv "$work/app.dill" "$out/app.dill"
    (cd "$out" && sha256sum app.dill > app.dill.sha256)
    printf 'Kernel only: transfer out/{app.dill,app.dill.sha256} for phone-aot, or run x64-aot with an existing x64 loader.\n'
    ;;
phone-aot|x64-aot)
    [[ ! -e $out/libapp.so ]] || die 'Refusing to overwrite out/libapp.so.'
    read -r hash name < "$out/app.dill.sha256"
    [[ $name == app.dill && $hash =~ ^[0-9a-f]{64}$ ]] && check "$hash" "$out/app.dill" || die 'Kernel transfer checksum mismatch.'
    runner=()
    if [[ $mode == phone-aot ]]; then
        [[ $(uname -m) == aarch64 && -x /system/bin/linker64 ]] || die 'Phone snapshotter needs Android ARM64, not glibc Linux.'
        gen=${PHONE_GEN_SNAPSHOT:-$HOME/DSH-Geek/full-android-build/flutter/bin/cache/artifacts/engine/android-arm64-release/linux-arm64/gen_snapshot}
        check "$phone_sha" "$gen" || die 'Wrong phone gen_snapshot.'
    else
        if [[ $(uname -m) != x86_64 ]]; then
            [[ -x ${X64_SYSROOT:-}/lib64/ld-linux-x86-64.so.2 && -n ${X64_SYSROOT:-} ]] || die 'Requires native glibc x86-64 or existing qemu-x86_64 + X64_SYSROOT.'
            runner=(qemu-x86_64 -L "$X64_SYSROOT")
        fi
        zip=$cache/rk-compiler-linux-x64.zip
        fetch android-arm64-release/linux-x64.zip "$x64_sha" "$zip"
        unzip -q "$zip" gen_snapshot -d "$work"
        gen=$work/gen_snapshot
    fi
    "${runner[@]}" "$gen" "--old_gen_heap_size=$heap" --deterministic --snapshot_kind=app-aot-elf \
        "--elf=$work/libapp.so" "$out/app.dill"
    grep -aFq "$vm_id" "$work/libapp.so" || die 'Output lacks the release engine VM snapshot ID.'
    mv "$work/libapp.so" "$out/libapp.so"
    (cd "$out" && sha256sum libapp.so)
    ;;
*) die 'Usage: bash rk-compile.sh [kernel|phone-aot|x64-aot]' ;;
esac
