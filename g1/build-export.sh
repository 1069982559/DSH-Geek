#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077
root=$(dirname "$(realpath "$0")")
jar=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-34/android-34/android.jar}
[[ -r "$jar" ]] || { printf 'Set ANDROID_JAR to a readable Android SDK platform jar\n' >&2; exit 1; }
out="$root/build"
mkdir -p "$out"
work=$(mktemp -d "$out/work.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work"/{classes,dex,assets,lib/arm64-v8a}
python "$root/stage-runtime.py" "$work/lib/arm64-v8a"
pty="$work/lib/arm64-v8a/libdshpty.so"
clang -std=c11 -Wall -Wextra -Werror -Oz -fPIE -pie -Wl,-s "$root/native/pty.c" -o "$pty"
patchelf=${PATCHELF:-$(command -v patchelf || printf '%s' "$PREFIX/glibc/bin/patchelf")}
"$patchelf" --remove-rpath "$pty"
[[ -z $("$patchelf" --print-rpath "$pty") ]]
python "$root/bundle-probe.py" "$root/probe.js" "$work/assets/probe.js"
python "$root/stage-engine.py" "$work/assets/engine.zip" @deepseek-ai/dsh-llm-deepseek-api-key @deepseek-ai/dsh-subprocess-local @deepseek-ai/dsh-launch-environment @deepseek-ai/dsh-session-persistence-jsonl
cp "$root/engine-smoke.mjs" "$root/session-restart.mjs" "$work/assets/"
aapt2 link -o "$work/base.apk" -I "$jar" --manifest "$root/AndroidManifest.xml" -A "$work/assets"
javac --release 8 -classpath "$jar" -d "$work/classes" "$root"/src/*.java
d8 --min-api 29 --lib "$jar" --output "$work/dex" "$work"/classes/dev/dshgeek/probe/*.class
(cd "$work/dex" && zip -q "$work/base.apk" classes.dex)
(cd "$work" && zip -q -1 base.apk lib/arm64-v8a/*.so)
key="$out/local-probe.keystore"
[[ -s "$key.pass" ]] || { printf 'Provision the local signing password file first.\n' >&2; exit 1; }
if [[ ! -f "$key" ]]; then
    keytool -genkeypair -keystore "$key" -alias probe -storepass:file "$key.pass" -keypass:file "$key.pass" \
        -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=Local Engineering"
fi
apk=DSH-Geek-G1-com.dshtermux.apk
apksigner sign --ks "$key" --ks-pass "file:$key.pass" --key-pass "file:$key.pass" \
    --out "$work/$apk" "$work/base.apk"
apksigner verify --verbose "$work/$apk"
unzip -tq "$work/$apk"
mv "$work/$apk" "$out/$apk"
(cd "$out" && sha256sum "$apk")
