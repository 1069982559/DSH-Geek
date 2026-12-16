#!/usr/bin/env bash
set -eu
umask 077
cd "$(dirname "$0")"
sdk="$HOME/android-sdk/platforms/android-34/android-34"
w=$(mktemp -d)
trap 'rm -rf -- "$w"' EXIT
mkdir -p "$w/classes" ../build
javac --release 8 -cp "$sdk/android.jar:$sdk/uiautomator.jar:$sdk/optional/android.test.base.jar" -d "$w/classes" FilesSmoke.java
d8 --min-api 29 --lib "$sdk/android.jar" --classpath "$sdk/uiautomator.jar" --classpath "$sdk/optional/android.test.base.jar" --output "$w/files.jar" "$w/classes/smoke/FilesSmoke.class"
mv "$w/files.jar" ../build/v17-files.jar
