set -euo pipefail
B=$PWD
S=$B/project
G=$B/gradle-9.3.1/bin/gradle
sdkrev=ae9b586f34a8443573f82ef57c3bf914a908cbf7

fetch() {
    local url=$1 sum=$2 algo=$3 dst=$B/downloads/${4:-${1##*/}}
    if [[ ! -f $dst ]]; then
        curl -q -fLsS --proto '=https' --proto-redir '=https' --connect-timeout 20 --retry 2 -o "$dst.part" "$url"
        printf '%s  %s\n' "$sum" "$dst.part" | "$algo" -c -
        mv "$dst.part" "$dst"
    else
        printf '%s  %s\n' "$sum" "$dst" | "$algo" -c -
    fi
}

sdkzip() {
    local zip=$1 dest=$ANDROID_HOME/$2 tmp
    [[ ! -d $dest ]] || return 0
    fetch "https://dl.google.com/android/repository/$zip" "$3" sha1sum
    tmp=$(mktemp -d)
    unzip -q "$B/downloads/$zip" -d "$tmp"
    mkdir -p "$(dirname "$dest")"
    mv "$tmp"/* "$dest"
    rmdir "$tmp"
}

case ${1:-} in
    gradle)
        fetch https://services.gradle.org/distributions/gradle-9.3.1-bin.zip b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06 sha256sum
        if [[ ! -x $G ]]; then
            tmp=$(mktemp -d); unzip -q downloads/gradle-9.3.1-bin.zip -d "$tmp"
            mv "$tmp/gradle-9.3.1" .; rmdir "$tmp"
        fi
        exit ;;
    sdk)
        sdkzip platform-34-ext7_r03.zip platforms/android-34 1f2e9478d6a7601425ceaa553311dc43191f103d
        sdkzip platform-35_r02.zip platforms/android-35 0bb560a90a7a2cbd0dd8348224d518b638fe7949
        sdkzip platform-36_r02.zip platforms/android-36 2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576
        sdkzip build-tools_r36_linux.zip build-tools/36.0.0 b0b6376977657e8ad9b969bacf4093601da2c6fb
        if [[ -n ${PREFIX:-} ]]; then
            fetch https://github.com/lzhiyong/android-sdk-tools/releases/download/36.0.0/android-sdk-tools-static-aarch64.zip cbe5446eedfe788d7fe01af3681f18d1544dce1bf5064e4847e150a95c8f44e4 sha256sum
            tmp=$(mktemp -d); unzip -q downloads/android-sdk-tools-static-aarch64.zip 'build-tools/*' -d "$tmp"
            install -m755 "$tmp"/build-tools/* sdk/build-tools/36.0.0/
            rm -r "$tmp"
            mkdir -p sdk/termux; install -m755 "$PREFIX/bin/aapt2" sdk/termux/aapt2
            sdk/termux/aapt2 version
            if [[ ! -d sdk/cmake/3.22.1 ]]; then
                fetch https://github.com/MrIkso/AndroidIDE-NDK/releases/download/cmake/cmake-3.22.1-android-aarch64.zip 5936755e4d2b28701f1195252188519cd0db18db100fe3406a5738decbe842cc sha256sum
                tmp=$(mktemp -d); unzip -q downloads/cmake-3.22.1-android-aarch64.zip -d "$tmp"
                mkdir -p sdk/cmake; mv "$tmp/3.22.1" sdk/cmake/; rmdir "$tmp"
            fi
            chmod u+x sdk/cmake/3.22.1/bin/{cmake,ninja}
            sdk/cmake/3.22.1/bin/cmake --version
            sdk/cmake/3.22.1/bin/ninja --version
        fi
        exit ;;
    ndk)
        if [[ -n ${PREFIX:-} && $(uname -m) == aarch64 ]]; then
            archive=android-ndk-r28c-aarch64-linux-android.tar.xz
            dest=$ANDROID_HOME/ndk/28.2.13676358
            if [[ ! -d $dest ]]; then
                fetch "https://github.com/HomuHomu833/android-ndk-custom/releases/download/r28/$archive" c540986ce9c4568c5cdc5adb04cbce7570f372f1f27314edd344e45e00f334f1 sha256sum
                tmp=$(mktemp -d); tar -xJf "$B/downloads/$archive" -C "$tmp"
                mkdir -p "$(dirname "$dest")"; mv "$tmp/android-ndk-r28c" "$dest"; rmdir "$tmp"
            fi
            "$dest/toolchains/llvm/prebuilt/linux-arm64/bin/clang" --version
        elif [[ $(uname -m) == x86_64 ]]; then
            sdkzip android-ndk-r28c-linux.zip ndk/28.2.13676358 a7b54a5de87fecd125a17d54f73c446199e72a64
        else
            printf 'No pinned NDK for this host.\n' >&2; exit 1
        fi
        exit ;;
    stage)
        python3 "$B/stage.py"
        if [[ ! -d flutter ]]; then
            tmp=$(mktemp -d)
            if [[ -n ${PREFIX:-} ]]; then
                archive=../toolchain/downloads/flutter_3.50.1_aarch64.tar.gz
                printf '%s  %s\n' d82e5ad172edd4cbe532120eb252d9267fa776462e5132d4dd37eec7bfa544d3 "$archive" | sha256sum -c -
                tar -xzf "$archive" -C "$tmp"
                cp ../toolchain/flutter/bin/cache/flutter_tools.{snapshot,stamp} "$tmp/flutter/bin/cache/"
            else
                fetch https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/flutter_linux_3.50.1-stable.tar.xz 4ad17fc8462fbcef2ba19ff4a78c0a16b7147fde1add8578e267ea62cdb92678 sha256sum
                tar -xf downloads/flutter_linux_3.50.1-stable.tar.xz -C "$tmp"
            fi
            mv "$tmp/flutter" .; rmdir "$tmp"
        fi
        [[ $(git -C flutter rev-parse HEAD) == "$sdkrev" && $(<flutter/bin/cache/dart-sdk/version) == 3.14.0 ]] || { printf 'Wrong staged Flutter/Dart SDK.\n' >&2; exit 1; }
        if [[ -n ${PREFIX:-} && ! -s flutter/bin/cache/artifacts/engine/android-arm64/flutter.jar ]]; then
            fetch https://storage.googleapis.com/flutter_infra_release/flutter/4d35714800b9266b6693a58e1225ecd7e9e45ed7/android-arm64/artifacts.zip 8f7be0039ed05e3f305fef165221174be30d5ab2d9417dff142340cc15b38cca sha256sum android-arm64-debug-artifacts.zip
            tmp=$(mktemp -d); unzip -q downloads/android-arm64-debug-artifacts.zip -d "$tmp"
            mkdir -p flutter/bin/cache/artifacts/engine/android-arm64
            mv "$tmp"/* flutter/bin/cache/artifacts/engine/android-arm64/; rmdir "$tmp"
        fi
        # Preserve a compatible staged resolution until its upstream lock changes.
        lock=$(sha256sum ../dsh-geek/app/pubspec.lock); lock=${lock%% *}
        if [[ ! -f $S/app/pubspec.lock || ! -f $S/.upstream-lock || $(<"$S/.upstream-lock") != "$lock" ]]; then
            install -m600 ../dsh-geek/app/pubspec.lock "$S/app/pubspec.lock"
            printf '%s\n' "$lock" > "$S/.upstream-lock"
        fi
        version=$(sed -n 's/^version: \([^+]*\)+.*/\1/p' "$S/app/pubspec.yaml")
        printf 'sdk.dir=%s\nflutter.sdk=%s\nflutter.versionName=%s\nflutter.versionCode=1\n' "$ANDROID_HOME" "$FLUTTER_ROOT" "$version" > "$S/app/android/local.properties"
        if [[ -n ${PREFIX:-} ]]; then
            printf 'cmake.dir=%s/cmake/3.22.1\n' "$ANDROID_HOME" >> "$S/app/android/local.properties"
        fi
        exit ;;
    packages)
        bash "$B/build.sh" stage
        if [[ ! -d $PUB_CACHE/hosted ]]; then
            tmp=$(mktemp -d)
            cp -a ../toolchain/home/.pub-cache/{hosted,hosted-hashes} "$tmp/"
            mkdir -p "$PUB_CACHE"; mv "$tmp"/{hosted,hosted-hashes} "$PUB_CACHE/"; rmdir "$tmp"
        fi
        if [[ -n ${PREFIX:-} ]]; then
            (cd "$FLUTTER_ROOT/packages/flutter_tools" && "$FLUTTER_ROOT/bin/cache/dart-sdk/bin/dart" pub get --offline)
            [[ $(<flutter/bin/cache/flutter_tools.stamp) == "$sdkrev:" && -s flutter/bin/cache/flutter_tools.snapshot && ! flutter/packages/flutter_tools/pubspec.yaml -nt flutter/packages/flutter_tools/pubspec.lock ]] || { printf 'Prepared Flutter CLI snapshot missing/stale.\n' >&2; exit 1; }
        fi
        cd "$S/app"; exec "$FLUTTER_ROOT/bin/flutter" pub get --offline ;;
    prebuilt-plan) tasks=(:app:assembleArm64Release --dry-run) ;;
    prebuilt-deps) tasks=(:app:checkArm64ReleaseAarMetadata) ;;
    prebuilt-android) tasks=(':jni:buildCMakeRelWithDebInfo[arm64-v8a]' :app:processArm64ReleaseResources :app:compileArm64ReleaseJavaWithJavac) ;;
    prebuilt-apk)
        [[ -s $B/rk-out/libapp.so ]] || { printf 'Awaiting transferred %s/rk-out/libapp.so\n' "$B" >&2; exit 1; }
        python3 "$B/check-aot.py" "$B/rk-out/libapp.so"
        tasks=(:app:assembleArm64Release) ;;
    prebuilt-hooks) tasks=() ;;
    configure) tasks=(help) ;;
    resources) tasks=(:app:generateArm64DebugResValues) ;;
    plan) tasks=(:app:assembleArm64Debug --dry-run) ;;
    apk)
        tasks=(:app:assembleArm64Debug) ;;
    *) printf 'usage: bash run {stage|gradle|sdk|ndk|configure|resources|plan|packages|apk|prebuilt-plan|prebuilt-deps|prebuilt-android|prebuilt-hooks|prebuilt-apk}\n' >&2; exit 2 ;;
esac

bash "$B/build.sh" packages
[[ -s $S/app/android/app/src/geek/AndroidManifest.xml && -s $S/app/.flutter-plugins-dependencies ]] || { printf 'Missing staged Geek manifest or plugin metadata.\n' >&2; exit 1; }
for key in DSH_GEEK_RUNTIME_DIR DSH_GEEK_WORKSPACE_SRC; do
    grep -q "$key" "$S/app/android/app/build.gradle.kts" || { printf 'Staged app Gradle script does not consume %s yet.\n' "$key" >&2; exit 1; }
done
for dir in "$DSH_GEEK_RUNTIME_DIR/assets" "$DSH_GEEK_RUNTIME_DIR/jniLibs/arm64-v8a" "$DSH_GEEK_WORKSPACE_SRC"; do
    [[ -d $dir ]] || { printf 'Missing workspace directory: %s\n' "$dir" >&2; exit 1; }
done
args=()
# Keep every class and resource in the local engineering package; full-program
# shrinking competes with the Termux session for memory on this build host.
if [[ $1 == prebuilt-apk ]]; then args+=(-Pshrink=false); fi
gradle_timeout=600
gradle_heap=768m
if [[ $1 == prebuilt-android || $1 == prebuilt-apk ]]; then
    gradle_timeout=1800
    gradle_heap=1152m
    args+=(-Pkotlin.incremental=false)
    if [[ $1 == prebuilt-android ]]; then args+=(--offline); fi
fi
if [[ $1 == prebuilt-* ]]; then
    cmp "$S/app/pubspec.lock" "$B/../dsh-geek/app/build/full-src/app/pubspec.lock"
    [[ -s $DSH_GEEK_DEBUG_KEYSTORE ]] || { printf 'Missing engineering keystore\n' >&2; exit 1; }
    args+=(--init-script "$B/prebuilt.gradle" --no-build-cache)
    if [[ $1 == prebuilt-apk || $1 == prebuilt-hooks ]]; then
        # Flutter recognizes SDKs by platform-tools or licenses, not platforms/.
        if [[ -n ${PREFIX:-} && ! -d $ANDROID_HOME/platform-tools ]]; then
            fetch https://github.com/lzhiyong/android-sdk-tools/releases/download/36.0.0/android-sdk-tools-static-aarch64.zip cbe5446eedfe788d7fe01af3681f18d1544dce1bf5064e4847e150a95c8f44e4 sha256sum
            unzip -qo downloads/android-sdk-tools-static-aarch64.zip 'platform-tools/*' -d "$ANDROID_HOME"
        fi
        (cd "$S/app" && FLUTTER_RECORD_USE=false timeout -k 10 180 "$FLUTTER_ROOT/bin/cache/dart-sdk/bin/dart" --old_gen_heap_size=384 \
            --packages="$FLUTTER_ROOT/packages/flutter_tools/.dart_tool/package_config.json" "$B/native-assets.dart" "$B/hook-out")
        [[ $1 != prebuilt-hooks ]] || exit 0
    fi
fi
if [[ -n ${PREFIX:-} ]]; then
    args+=(-Pandroid.aapt2FromMavenOverride="$ANDROID_HOME/termux/aapt2" -Dorg.gradle.native=false -Dorg.gradle.vfs.watch=false)
fi
cd "$S/app/android"
timeout -k 15 "$gradle_timeout" "$G" --no-daemon --no-parallel --max-workers=1 --console=plain \
    "-Dorg.gradle.jvmargs=-Xmx$gradle_heap -XX:MaxMetaspaceSize=640m -XX:ReservedCodeCacheSize=256m -XX:+UseSerialGC" \
    -Dorg.gradle.internal.http.connectionTimeout=10000 -Dorg.gradle.internal.http.socketTimeout=20000 \
    -Pkotlin.compiler.execution.strategy=in-process -Pandroid.builder.sdkDownload=false \
    -Ptarget-platform=android-arm64 -Ptarget=lib/main.dart "-Pdart-defines=$(printf 'DSH_GEEK_BUILD=1' | base64)" \
    "${args[@]}" "${tasks[@]}" 2>&1 | tee "$B/logs/$1.log"
