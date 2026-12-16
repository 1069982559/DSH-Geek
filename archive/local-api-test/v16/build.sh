#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
jar="$HOME/android-sdk/platforms/android-34/android-34/android.jar"
mkdir -p ../build
w=$(mktemp -d "$PWD/../build/v16.XXXXXXXX")
trap 'rm -rf -- "$w"' EXIT
mkdir "$w/classes" "$w/dex"
javac --release 8 -classpath "$jar" -d "$w/classes" ChatProbe.java
d8 --min-api 29 --lib "$jar" --output "$w/dex" "$w"/classes/com/dshtermux/v16test/*.class
aapt2 link -I "$jar" --manifest AndroidManifest.xml -o "$w/test.apk"
(cd "$w/dex" && zip -q "$w/test.apk" classes.dex)
# Use the same local engineering debug signer as the existing UI probe.
key=../../g1/build/local-probe.keystore
apksigner sign --ks "$key" --ks-pass "file:$key.pass" --key-pass "file:$key.pass" --out "$w/signed.apk" "$w/test.apk"
apksigner verify "$w/signed.apk"
mv "$w/signed.apk" ../build/v16-termux-chat-tester.apk
