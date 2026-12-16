#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to the API 34 platform jar}"
key=${TEST_KEYSTORE:-../g1/build/local-probe.keystore}
pass=${TEST_PASS_FILE:-$key.pass}
[[ -r $ANDROID_JAR && -r $key && -s $pass ]] || { printf 'Missing platform jar, engineering signer or password file.\n' >&2; exit 1; }
mkdir -p build
work=$(mktemp -d "$PWD/build/tester.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/dex"
javac --release 8 -classpath "$ANDROID_JAR" -sourcepath "$work/classes" -d "$work/classes" V11Live.java V11Setup.java
d8 --min-api 29 --lib "$ANDROID_JAR" --output "$work/dex" "$work"/classes/com/dshtermux/apitest/*.class
aapt2 link -I "$ANDROID_JAR" --manifest export/AndroidManifest.xml -o "$work/test.apk"
(cd "$work/dex" && zip -q "$work/test.apk" classes.dex)
zip -q "$work/test.apk" assets/v11.cjs assets/v11-guard.cjs assets/v11.yml
apksigner sign --ks "$key" --ks-key-alias "${TEST_KEY_ALIAS:-probe}" --ks-pass "file:$pass" --key-pass "file:$pass" --out "$work/signed.apk" "$work/test.apk"
apksigner verify "$work/signed.apk"
mv "$work/signed.apk" build/v11-tester.apk
