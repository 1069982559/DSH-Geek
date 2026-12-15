<p align="center">
  <a href="README.md">简体中文</a> · <b>English</b>
</p>

# DSH-Geek

`release/v18-single-apk` tracks **Single v65** (latest build: **v65**), an experimental ARM64 Android community build. **Official DSH** ([`deepseek-ai/deepseek-harness`](https://github.com/deepseek-ai/deepseek-harness), with official `@deepseek-ai/dsh` 0.3.0-rc.2 as the engine/protocol/plugin baseline) is the upstream reference. The frontend starts from the pinned DSH Go 1.7.0 community branch (`ccch1mneyyy/dsh-Go`) and is adapted for Geek; DSH Go is a side branch built on DSH, not upstream. The backend is `dsh-termux` 0.3.0-rc.2-termux.2 running natively inside Termux: there is no PRoot, VM or Linux virtual layer. It intentionally uses `com.termux` so it can stand in for official Termux and use the official Termux package repositories; it is not an official Termux, DSH official, or DSH Go release, and it cannot share a device with the official Termux app.

**Upstream terminology:** compatibility, protocol and feature decisions follow official DSH. `export/upstream-revision` pins the DSH Go community-branch commit used as the patch-generation frontend base; it does not make DSH Go upstream.

[完整前端适配清单](single-apk/frontend-matrix.md) · [DSH 核心适配表（以官方 DSH 为上游）](single-apk/dsh-core-matrix.md) · [单 APK 构建说明](single-apk/README.md) · [v65 abwrap 沙箱与官方媒体收口](single-apk/tests/v56-native-rpc-spike.txt) · [v53 官方 Harness 品牌与 DSH Geek 仓库](single-apk/tests/v53-official-harness-brand.txt) · [v47 构建与验证记录](single-apk/tests/v47-offline-core.txt)

![DSH-Geek Single v65: verified UI paths, backend-only coverage, closed-by-design items, unconnected features, and pending tests](single-apk/frontend-status.svg)

This repository contains integration sources and tests, not APKs, signing material, or a copy of official DSH or the pinned DSH Go source checkout. `export/root-files` lists every tracked path. `export/upstream-files` lists the pinned-source (DSH Go frontend branch) paths covered by the single Git patch (including new Dart, Kotlin, XML, frontend tools and offline UI tests).

## Recreate the source tree

```sh
gh repo clone 1069982559/DSH-Geek
cd DSH-Geek
bash export/make-export.sh
git -C dsh-go status --short
```

The script needs Bash and Git. It fetches just the pinned DSH Go community-branch commit of `ccch1mneyyy/dsh-Go`, checks its ID, then applies the patch to a new detached checkout and its index. The staged changes shown by the last command are expected. It refuses to use an existing `dsh-go` directory. For offline setup, set `UPSTREAM_SOURCE` to an absolute path to a local Git repository containing `export/upstream-revision`'s commit. The pinned checkout's license and third-party notices remain there.

## Inputs Not Included

| Component | Source entry point | External inputs and limits |
| --- | --- | --- |
| G1 native workspace | `bash g1/build-export.sh` | ARM64 Termux, native Node/Bash and modules, Android API 34 JAR (`ANDROID_JAR`), JDK, Clang, patchelf and Android packaging tools. This is an engineering APK, not a reproducible replacement for the pinned signed APK below. |
| Bionic runtime payload | `python3 full-runtime/stage.py` | Exact signed base APK at `g1/build/DSH-Geek-G1-com.dshtermux.apk`, its pinned native assets, upstream bridge and installed `$PREFIX/lib/dsh-termux` version `0.2.2-rc.5-termux.1`. The script checks its inputs; do not bypass hashes for a locally rebuilt APK. |
| Lightweight Flutter host | `python3 flutter-host/deps.py --fetch`, then `python3 flutter-host/build-export.py --assets PATH --libapp PATH` | Same pinned G1 APK and matching signer, verified host dependencies, compatible ARM64 product AOT library and Flutter assets. `sample.py` needs an already provisioned toolchain and Pub cache. This is not the full frontend. |
| Full Android frontend | `bash full-android-build/run` with an explicit phase | Requires JDK, Gradle 9.3.1, matching Android SDK/build-tools, NDK/CMake, Flutter 3.50.1/Dart 3.14.0 and resolved Pub/Maven dependencies. See `full-android-build/build.sh` for the `gradle`, `sdk`, `ndk`, `stage`, `packages` and assembly phases. Prebuilt assembly additionally expects matching generated frontend assets, package resolution, native assets and `full-android-build/rk-out/libapp.so`. No worker or transfer configuration is supplied. |

`toolchain/README.md` documents the ARM64 Flutter distribution and CLI bootstrap. Its references to cached files and logs describe a provisioned machine, not a fresh clone. The full frontend helpers are under `dsh-go/app/tool/` after export. Several paths assume Termux and a prepared SDK/cache; the source export by itself is not a turnkey or bit-for-bit APK build.

For local engineering signing, provision `g1/build/local-probe.keystore.pass` privately (single line, owner-only permissions). The export builders read the file, never a checked-in password. The alias is `probe`; where an existing signature is required, provision the corresponding keystore separately. G1 can generate a new local signer for a standalone test, but it will not match the pinned APK. Neither signer nor password belongs in version control.

## Historical v17 Engine Fixture

The selected native Android layout is two apps: `com.termux` owns the DSH backend,
HOME, PREFIX and packages; `com.dshtermux` hosts the dsh-Go frontend. Its terminal
should request a separate PTY rather than attach to a Termux UI session. No PRoot,
container or second package tree is part of this layout. In the v15 Geek build,
Settings > Hosts > Workspace > Termux terminal requests `RUN_COMMAND` only after
a tap. A temporary IPv4 loopback listener and the Termux helper each verify a
separate one-time credential before spawning Bash. Closing the workspace disconnects it.
This is a line-mode terminal, not a full-screen emulator. v16 adds a main-chat
engine selector in that workspace. After confirmation and a full app restart,
the Flutter local host uses an owned stock Termux `dsh --profile web` instance.
The selection is opt-in because Flutter syncs saved provider credentials to its
local host. The default remains Bionic; the legacy workspace Chat tab does
not move. In v17 the native Files tab lists the selected Termux host's default
workspace, read-only (names, subdirectories and refresh; no content editing).
It does not track a different workspace selected for an individual session.
No conversation history is copied. The native Termux HOME/PREFIX
remain unchanged; this DSH instance keeps data and its default workspace under
`$HOME/.local/share/dsh-go`. The stock profile supports core chat, not all
optional Geek bridge endpoints. A failed launch does not fall back to Bionic.

v17 adapts chat file staging for the pinned Termux attachment store, only in the
engine launched by this app. Staging returns an attachment receipt, not a file in
the workspace. An unknown module digest keeps official DSH behavior. The standalone
tests `local-api-test/termux-upload-wire.py` and `local-api-test/native-approval.cjs`
exercise synthetic attachment bytes and explicit write decisions in disposable
homes, without a paid model or user credentials.

Official Termux must have `allow-external-apps = true` in
`~/.termux/termux.properties` (apply with `termux-reload-settings`), and the
user must grant the DSH-Geek app the Android Termux command permission. This
is broad access to Termux, not a terminal-only grant. No root is required.
The helper expects the installed Termux `node` and `dsh-termux/node_modules/node-pty`.
Run `python local-api-test/termux-pty-wire.py <release.apk>` inside Termux to
check the packaged helper. It does not test Android's permission or IPC policy.

`node local-api-test/shared-termux-pty.cjs` checks only the backend primitive in
official Termux using its installed DSH `node-pty`. Two new shells share a test
file and the same tools, but have distinct TTYs, directories and shell state;
closing one leaves the other responsive. It does not start the DSH service,
attach to any existing session, or validate Android cold-start and pairing.

See [the separate tester](local-api-test/README.md) for signing, fixture contents, preflight, and opt-in backend checks. Those checks are not end-to-end Flutter frontend tests.

## Optional ARM64 Compiler

The G98 compiler scripts operate on local directories, not a provisioned worker. With a matching offline Pub resolution under `dsh-go/app/build/full-src`, generated plugin registrant and localizations, pinned Flutter/engine SDK, populated package cache, and an existing `full-android-build/downloads` directory, `python3 full-android-build/rk-src.py` prepares a local compiler-input archive. It includes dependency Dart sources and a product platform binary: do not commit it, publish it, or assume its contents are reviewed merely because the script is tracked.

In a fresh private build directory, inspect the locally generated bundle, unpack it to `src/`, and run `bash /path/to/rk-compile.sh kernel` on glibc Linux ARM64 with sufficient RAM (6 to 8 GiB Dart heap). The script checks the entrypoint, SDK and product platform. Its `out/app.dill` and checksum are inputs to `x64-aot` on glibc x86-64 or `phone-aot` on compatible Android ARM64 with the pinned `PHONE_GEN_SNAPSHOT`. The optional `rk-snapshot-host.sh` expects `rk-compile.sh` in the working directory and a compatible Debian host with authenticated APT metadata; it extracts current candidate packages rather than pinning a distro snapshot. Public downloads may be needed. Only after validating the resulting `out/libapp.so` with `full-android-build/check-aot.py` should it be supplied as `full-android-build/rk-out/libapp.so` for the corresponding build. No SDK, archive, kernel, AOT output, worker access or transport configuration is included.

## Maintain the Baseline

Coordinate a stable snapshot before refreshing. The root ignores new files by default, including the nested checkout, SDKs, caches, packages, signing material, logs, home directories, device records and private worker configuration. Never use a recursive forced add. For a new source file, review it and add its exact path to the appropriate manifest first.

```sh
candidate=$(mktemp)
python3 export/refresh-patch.py > "$candidate"
cmp "$candidate" export/geek.patch
```

A difference is a candidate change, not approval to publish. The exporter uses a temporary index and object directory, includes new files, and changes the legacy Gradle signing literals to a password-file lookup. It refuses unexpected paths. Review and scan the candidate locally before replacing the tracked patch, then test `make-export.sh` in another fresh checkout. Stage only named paths, compare the index with the manifest and scan both the entire staged diff and its blobs before committing. Treat edits to the original local G1/Flutter signing scripts as changes to port into their `build-export` counterparts; do not stage the originals.
