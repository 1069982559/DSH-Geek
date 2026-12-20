#!/usr/bin/env bash
set -euo pipefail
root=$(cd -P -- "$(dirname -- "$0")/.." && pwd)
repo=$(cd -P -- "$root/.." && pwd)
baseline=${BASELINE:-$(dirname -- "$repo")/DSH-Geek/full-android-build}
lib=$baseline/gradle-9.3.1/lib
compiler=$lib/kotlin-compiler-embeddable-2.2.21.jar
stdlib=$lib/kotlin-stdlib-2.2.21.jar
if [[ ! -f $compiler || ! -f $stdlib ]]; then
    printf 'native-profile-smoke: Kotlin 2.2.21 baseline not found at %s\n' "$lib" >&2
    exit 1
fi
stage=$(mktemp -d "${TMPDIR:-/tmp}/native-profile-smoke.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
classes=$stage/classes
mkdir -p "$classes"
compiler_cp=$compiler:$stdlib:$lib/kotlin-script-runtime-2.2.21.jar:$lib/kotlin-reflect-2.2.21.jar:$lib/annotations-24.0.1.jar:$lib/kotlinx-coroutines-core-jvm-1.10.2.jar
java -Xmx512m -cp "$compiler_cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 1.8 -classpath "$stdlib" -d "$classes" \
    "$root/NativeProfileStore.kt" "$root/tests/NativeProfileStoreTest.kt"
java -cp "$classes:$stdlib" io.github.ccch1mneyyy.dsh_app.runtime.NativeProfileStoreTestKt "$root"
