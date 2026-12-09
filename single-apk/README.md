# Single APK guest prototype

This experiment starts at Geek v17 (`abaa9d9`). Keep the existing remote
controls as test infrastructure; neither control implementation is part of the
APK. Install the prototype only on a disposable primary-user ARM64 Android
device with no existing Termux installation. It is an independently signed
fork with the same package name, not an update for the user's Termux.

## Build

Run `python3 single-apk/build.py` in this worktree with the provisioned Geek
build tree alongside it (or set `BASELINE` to that tree). The script verifies
the exact v17 APK and manifest, installed official v0.118.0 donor APK,
and selected build tools; it uses the pinned upstream terminal source revision.
`TERMUX_APK` can point to an existing copy of the same official APK. Output:
`single-apk/build/DSH-Geek-single-v18-direct.apk`. An in-place upgrade requires
the existing local guest signer under `single-apk/build/`; the builder checks
its certificate and does not mint a replacement. The earlier terminal-only
prototype remains at `single-apk/build/DSH-Geek-single-guest.apk`. Build inputs,
signer and outputs stay local. Do not publish the APK as an official build.

## Verified on the guest

Android 15/API 35, primary user 0, SELinux enforcing. The official baseline and
the prototype were tested sequentially, not installed side by side. Only the
disposable baseline was removed, after preserving its receipt and rollback APK.

| Check | Result |
| --- | --- |
| Official baseline | Termux 0.118.0, UID 10115; signed APT, Git 2.56.1, `git init` passed |
| Combined APK | `com.termux`, UID 10116, min SDK 29, target SDK 28; installed APK SHA-256 `d5c0ccf7cf4eebf5d0b002a7e2ee2461360ca39f9be552fb8a1d123b8c17cdb9` |
| Flutter | `LauncherMist` opened `MainActivity`; onboarding displayed `DSH` and `Start` |
| Terminal | The terminal activity alias opened a PTY; Bash ran from `/data/data/com.termux/files/usr/bin/bash` on `/dev/pts/1` |
| Official packages | Real Git repository initialization succeeded, and `.git` was owned by UID 10116; no root, PRoot, custom package source, or disabled TLS/signature checks |

The 2022 bootstrap and today's repository are not initially ABI-compatible:
installing Git alone left `libcrypto.so.3` missing on **both** installations.
A normal signed `apt-get dist-upgrade` in the disposable prefix resolved it.
`tests/guest-terminal-smoke.bash` runs from the guest's ordinary terminal, not
the host shell. RK receipts and the rollback APK from this run are in
`/var/tmp/dsh-single-guest.E4qqZDPg/`.

## Boundary

This proof combines the existing Flutter application with the upstream Termux
terminal emulator, view, JNI libraries and pinned bootstrap. The installer and
activity are fork code. It is not the full upstream Termux app or service: the
PTY is activity-scoped. The terminal was verified via its explicit launcher;
the Flutter workspace navigation path has not yet been exercised end-to-end.

## v18 direct host

v18 launches `$PREFIX/bin/node` as the application UID. There is no external
command permission, exported command service or fallback to Bionic. The engine
workspace is `$HOME/.local/share/dsh-go/root/workspace`. `provision/install.bash`
is a manual guest fixture for a previously updated prefix, **not** an automatic
first-run installer. It pins Node 24.23.0 and the Android DSH distribution
0.2.2-rc.5-termux.1; two native addons are pinned binaries from a public issue
attachment, not official Termux packages. The installer and probe currently
guard against accidental use outside the test UID 10116. No production signer,
provider credentials or user HOME were transferred.

The v18 APK SHA-256 is `7c6301f09ee707cec55013d987be001d1bd221134ce78a0ac29030487eca523e`.
An in-place v17 to v18 upgrade preserved the app UID and installed prefix.
`provision/probe.cjs` verified the unauthenticated denial, login and authenticated
`session/list` with a disposable home. Separately, on the actual Flutter launch,
the app's direct-host readiness callback completed those protocol checks before
reporting ready. Flutter displayed the empty Chats drawer and the running local
host. This is not a packet capture of an independent Flutter RPC or a test of a
model turn. No message was sent.

`tests/v18-direct-guest.txt` records UI stop, Android force-stop/cold start,
loopback-only listener ownership, and the reversible missing-entry-point test.
The missing dependency failed explicitly without starting a Bionic child; after
restoration the engine started again. Android force-stop does not test killing
only the parent PID. Clean-device first-run provisioning and an end-to-end chat
turn remain separate gates.
