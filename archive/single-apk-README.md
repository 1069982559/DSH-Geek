# Single APK guest prototype

This community beta starts at Geek v17 (`abaa9d9`). Keep the existing remote
controls as test infrastructure; neither control implementation is part of the
APK. Install it on a primary-user ARM64 Android device with no existing Termux
installation. It intentionally uses the `com.termux` package name so it can
stand in for official Termux and use the official Termux package repositories;
it is independently signed, cannot coexist with the official Termux app, and
cannot receive official Termux APK updates.

## Build

Run `python3 single-apk/build.py` in this worktree with the provisioned Geek
build tree alongside it (or set `BASELINE` to that tree). The script verifies
the exact v17 APK and manifest, installed official v0.118.0 donor APK,
and selected build tools; it uses the pinned upstream Termux terminal source revision.
`TERMUX_APK` can point to an existing copy of the same official APK. Output:
`single-apk/build/DSH-Geek-v69.apk`. An in-place upgrade requires
the existing local guest signer under `single-apk/build/`; the builder checks
its certificate and does not mint a replacement. The provisioning supervisor
is compiled with Android ARM64 Clang (API 29). The earlier terminal-only
prototype remains at `single-apk/build/DSH-Geek-single-guest.apk`. Build inputs,
signer and outputs stay local. Publish only as an unofficial community build,
never as an official DSH, DSH Geek, or Termux release.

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
workspace is `$HOME/.local/share/dsh-geek/root/workspace`. `provision/install.bash`
is a manual guest fixture for a previously updated prefix, **not** an automatic
first-run installer. From v54 it installs the Android DSH distribution
0.3.0-rc.2-termux.1 with the repository's Node 24 ABI 137 build (no exact
version pin) and no separate addons archive. The installer and probe currently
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
only the parent PID. Those results apply to v18 with a pre-provisioned prefix.

## v19 first-run guest

The first local engine start now also bootstraps the prefix without opening the
terminal. Then it refreshes the official Termux main repository with the
packaged trust roots, upgrades the bootstrap, installs pinned Node and util-linux,
and downloads the digest-pinned DSH distribution and its dependencies. HTTPS
and APT verification remain enabled. The extra native addons are still third-party
test inputs; their provenance and distribution terms remain a release blocker.

The installer checks the packaged CLI before publishing the DSH directory with
a same-filesystem rename. Interrupting before publication leaves no half-installed
DSH directory; a retry can configure interrupted dpkg transactions. A hard kill
can leave a temporary staging directory. An existing DSH directory (including
v18's) is left alone and is still checked by `DirectHost`. Preparation is bounded
to 15 minutes after the bootstrap and runs under the app's own UID. `DshProvision`
in logcat reports fixed phase names, and startup failures surface the phase in
runtime diagnostics. The existing authenticated `session/list` gate still
determines `Running`.

Local checks: `bash single-apk/tests/provision-smoke.bash` tests the supervisor's
mutual exclusion, cancellation, exit and retry, plus installer failure/retry and
the existing-install no-op. `--live-artifacts` additionally exercises the real
downloads, hashes, CLI and publication with the local Termux Node and a temporary
prefix (APT is stubbed; no packages are installed on the host).

The [v19 guest receipt](tests/v19-first-run-guest.txt) records a clean
Android 15 ARM64 installation, repository failure without connectivity and
successful retry, authenticated readiness, UI stop, and cold start reusing the
installed runtime. The guest had no previous `com.termux` and no terminal was
opened. The separate v18 guest was left intact.

To repeat acceptance on a **fresh disposable primary-user ARM64 guest**:

1. Verify `com.termux` is absent; install only the v19 APK. Do not open the
   terminal or provision anything manually. Open Flutter and start the local
   engine. It must reach `This phone, Running`, with `Termux setup: complete`
   followed by `[dsh-app] authenticated direct Termux ready`.
2. Verify the loopback-only socket and same-UID Node processes. Stop the local
   engine and confirm both Node processes and the listener go away. Cold-open
   and start again; it must reuse the installed runtime without downloading.
3. In a separate clean snapshot, start without network and check that diagnostics
   show a repository failure, not `Running`. Restore network and retry. Also
   interrupt while provisioning and verify a subsequent start recovers.

Mid-provision interruption during a real dpkg transaction was not exercised in
the guest; supervisor cancellation was tested locally. The follow-up DeepSeek
smoke passed on the same APK: normal key entry and sync, one new prompt with
the exact reply `88888`, and the reply visible after reopening the session.
Do not install the prototype over a phone's existing official Termux.

`tests/DeepSeekKeySmoke.java` drives the masked key form on the disposable
guest without a key in argv or log output. On Android 15, run the compiled dex
jar with `uiautomator runtest /system/framework/android.test.base.jar
<driver.jar> -c smoke.DeepSeekKeySmoke`. Pass the authorized test key on stdin.
Require `DSH_KEY_FORM_VERIFIED` and no instrumentation failure; `OK (1 test)`
alone can also be printed after an aborted run. This driver saves the key but
does not send a prompt.

## v20 backend regression

v19 reproduced `ATTACHMENT_WRITE_FAILED` for image upload: the Android
publication guard handled file objects and aliases but not the `objects/`
directory used for normalized images. v20 includes that directory in the same
private, no-clobber publication path. See the [guest receipt](tests/v20-backend-guest.txt).

For a backend-only rerun, extract `assets/termux-engine.js` from the exact
installed APK. From the disposable guest's native terminal, run
`node backend-smoke.cjs termux-engine.js <helper-sha256>`. The harness requires
the app UID, an isolated temporary HOME, and the supplied helper digest. It
does not access the app's normal credential store, send model requests, or
install plugins. `local-api-test/native-approval.cjs` is a separate offline
tool-approval fixture with a synthetic provider and a dedicated test preset.

## v20 Flutter guest

On 2026-12-10 a fresh Cuttlefish test1 guest (Android 15, ARM64, primary user 0)
installed only the v20 APK. The guest needed temporary WiFi plus host-side
veth/NAT to reach the Internet; those rules are test infrastructure and do not
persist. Automatic first-run provisioning reached `artifacts` and exited twice:
the app's curl to `github.com/user-attachments` stalled until its 180 s
max-time and produced no addons archive. The same pinned artifacts and hashes
downloaded correctly from the guest root shell, and the embedded install steps
run as UID 10115 published the engine. DirectHost then passed authenticated
`session/list` and reported `Running`. Automatic first-run over a flaky GitHub
attachment path remains unpassed.

The same install answered "Reply only with 88888." with exactly `88888` on a
real DeepSeek turn, and the completed chat stayed in the drawer; the attachment
chats also stayed in the session list, and a reopen check used the interrupted
chat. The masked Flutter key form saved the
key, the engine credential appeared, and clearing the key removed it from both
(the page showed `Not set`; the engine file had `refs: {}`). File and image
selection through the system document picker followed by Send produced a file
part and an image part in the engine; the model read the exact text and
described the red-white-red image, which was stored under the v20
`attachments/v1` publication paths. On the Flutter permission card, Decline
was recorded as `approval/decided: rejected` and left the target absent; Allow
once was recorded `allowed-once` and produced the exact 18-byte file. A long
reply was stopped as Interrupted; rename, archive, search, restore, branch and
pin were exercised. The Local engine page stopped both Node processes and
restarted to authenticated `Running`.

Not certified in this sweep: streaming chunk rendering and automatic WebSocket
reattach, Android Photo Picker or camera sources, dedicated file-editing and
media pages, and automatic provisioning when the GitHub attachment endpoint
stalls. The Files page and workspace add/switch/rename/pin paths did pass; the
terminal page failed with "Couldn't start terminal" under both Workspace write
and Full access, and the Web mode stayed on a clipped preview or a blank view.
On this guest the stock host exposes no workspace-write sandbox backend, so
shell commands fail closed and request escalation; file tools inside the
workspace still work. See the [v20 Flutter receipt](tests/v20-flutter-guest.txt).
The test key was cleared after the run; provider usage was about CNY 0.15.

## v22 terminal, toolchain and phone storage

v22 addresses the two highest-priority core gaps found by the v20 sweep. The
Standard agent preset now mounts `persistent-shell` (`pty` +
`terminal-bash`), and `@deepseek-ai/dsh-subprocess-local` treats `android` as
`linux` for its process inspector; both patches are applied by
`provision/install.bash` after the pinned DSH tarball is verified. The Flutter
Terminal page now opens a live bash tab and runs commands in the session
workspace. `DirectHost` also creates Termux-style `$HOME/storage` links when
the app already holds READ/WRITE or All-files access, so the AI and its shell
can use `/sdcard` and `~/storage/shared` as ordinary POSIX paths.

The rebuilt APK is `build/DSH-Geek-single-v22-local-artifacts.apk`
(SHA-256 `7304a819c0af76bf0db1e212f0f81ffdae29992b905fae538e09558bb3b34541`,
versionCode 22). The first-run phase logs `android patches` between
`artifacts` and `runtime check`. If the pinned tarball and addons are placed in
`$PREFIX/tmp/local-artifacts` as `dsh.tgz` and `addons.zip`, the installer uses
them after checking the same SHA-256 digests; this avoids the GitHub download
that stalled on this guest. The cache is optional and may be deleted after
installation.

The [v22 guest receipt](tests/v22-flutter-guest.txt) records the exact command
outputs: Git 2.56.1, Python 3.14.10, ripgrep 16.0.0, jq 1.8.2, tmux 3.8a and
Node 24.23.0; a session terminal write of `FRESH-STORAGE-22` to
`/sdcard/Download/dsh-storage-22.txt`; and the provisioning phase log.

## v30 storage bridge and package-install approval

v30 closes the two items that were left open by v22:

- `RuntimePlugin.onMethodCall` is patched at build time so `storageStatus`,
  `requestStorage` and `openAllFilesAccess` jump past the GEEK-only dispatch
  into the normal RuntimePlugin branch. Revoking READ/WRITE and All-files
  access, then tapping Permissions → Access phone files now shows the system
  permission dialog; after ALLOW the switch stays on and the engine restarts.
  The DSH Terminal wrote `STORAGE-BRIDGE-26` to
  `/sdcard/Download/dsh-storage-26.txt` and the host root read it back.
- `provision/install.bash` patches `@deepseek-ai/dsh-tool-bash`. For
  `apt`/`apt-get`/`pkg`/`dpkg -i`/`apk add` it calls `ctx.approval.request`
  once with the localized reason `Allow installing system packages? <command>`
  / `允许安装系统软件包？<command>`. Only that command runs with
  danger-full-access after approval; the session stays Workspace write, and the
  `never` (Full access) policy bypasses the prompt. This replaces the v29
  agent-preset plugin, which the preset loader rejected with
  `geek-package-approval: never started`.

The rebuilt APK is `build/DSH-Geek-single-v30-package-approval.apk`
(SHA-256 `034afa55f82b066a016d3a5d5e97baa77d0e61345620b0193bf5a182096cd3c7`,
versionCode 30). A v30 re-provision from the local artifact cache logged the
full `repository → package upgrade → runtime packages → artifacts → android
patches → runtime check → publish → complete` sequence.

The package path was exercised with a temporary DeepSeek key in a Standard /
Workspace-write chat: the model requested bash escalation, the app showed the
package approval card (`Allow installing system packages? pkg install -y
cowsay`), and one "Allow once" installed cowsay. `dpkg -s cowsay` reports
`install ok installed`, and the package survived the v30 reprovision. The key
was removed from the guest afterwards. The classifier, including env-prefixed
and `sudo` forms, is covered by `tests/package-approval.test.mjs`. See the
[v30 receipt](tests/v30-storage-package-guest.txt).

## v31 model selection and custom channel

v31 is an acceptance round on the same v30 APK, not a new APK. The test key was
re-entered through Account and kept in the guest at the user's request.

- Models → New chat defaults saved `V4 Pro / Max`; a new chat inherited it and
  the real turn recorded `deepseek-official / deepseek-v4-pro / max` in the
  session.
- In-chat switch to `V4.1 Flash / Low` produced a second real turn and recorded
  `deepseek-official / deepseek-flash / low`.
- A custom OpenAI-compatible provider `DeepSeekCustom`
  (`https://api.deepseek.com/v1`) discovered two models, passed
  `Test connection` (`Connected · Listed 2 models`), and completed a real turn
  recorded as `custom-deepseekcustom / deepseek-flash / low`.
- Engine restart and a prefix re-provision preserved the key, the custom
  channel, and the last-choice default. Deleting the custom channel returned
  to one ready provider; the stale last choice prompted a reselect.
- Following official DSH, this engine supports only a last-choice default;
  the DSH Geek fixed-default UI was later removed (no fixed default).
  npm/pnpm package-install approval was still missing at v31; v33 adds it.

The APK remains `DSH-Geek-single-v30-package-approval.apk`. See the
[v31 receipt](tests/v31-model-guest.txt) for session IDs, token counts, and the
restart/re-provision evidence.

## v32 skills, subagents and automation

v32 also runs on the same v30 AOT. The retained test key was reused only for the
real model turns.

- A skill at `$DSH_HOME/skills/v32-test/SKILL.md` appeared in a **new**
  session's Skills page; “Use in chat” inserted `/v32-test ` and the model
  replied exactly `V32-SKILL-OK`. An already-open session did not pick up the
  new skill. The UI's `~/.dsh` hint does not match the engine's DSH_HOME.
- The model spawned two one-shot subagents; Chat details reported
  `Subagents 2`, both Completed, with labels and child sessions. A request to
  form an Agent Team produced two continuable subagents (`TEAM-V32-OK` each),
  but the Agent Team page stayed `Members 0 / Tasks 0` and the Lead's
  `agentTeam.tasks` stayed empty. The installed bundles mark the experimental
  team profile retired.
- Automation `V32Automation` was created daily at 09:00 from the editor. Run
  now delivered the instruction to its linked chat and recorded
  `V32-AUTOMATION-OK`; history appeared after reopening the page, and
  edit/delete worked. A future timed occurrence was not waited for. No separate
  authorization card appeared; the explicit Create action is the user
  authorization.
- npm/pnpm package-install approval was still missing in v32; v33 closes it
  below.

See the [v32 receipt](tests/v32-skills-subagents-automation-guest.txt) for
session IDs and exact results.

## v33 pnpm, package approval and plugins

v33 is the first APK rebuilt since v30. The Flutter AOT is unchanged; the
installer now preinstalls pnpm and the bash approval classifier covers Node
package managers.

- `install.bash` installs pnpm 10.26.2 with npm when the prefix has npm, then
  points its entry at Termux's `env` shim. A failure is logged and leaves the
  base engine usable; the plugin page then reports pnpm missing. The installer
  also removes stale `pnpm`/`pnpx` entries before retrying, because a pnpm
  installed from a `su` shell carries the wrong SELinux categories and cannot
  be executed by the app's `untrusted_app_27` domain.
- The bash tool asks once before `npm`/`pnpm`/`yarn`/`npx` installs, with
  `Allow installing Node packages? …`; `apt`/`pkg`/`dpkg`/`apk` keep the
  system-package wording. `npm run`, `npm test`, `npm view`, `pnpm exec` and
  `--help` do not trigger the prompt.
- On a v30-to-v33 in-place upgrade and a runtime re-provision, DshProvision
  logged the existing phases and installed pnpm 10.26.2 under the app's
  SELinux categories. Plugin market then installed `Skin care` 0.3.1 into the
  local `web` profile. The installed sheet exposed a working Enable switch and
  Uninstall; disabling removed the bundle, re-enabling restored it, and
  uninstall removed the dependency and `node_modules` after the undo window.
- In a real Standard / Workspace-write chat, `npm install ... lodash@4.17.21`
  and `pnpm add ... lodash@4.17.21` both showed the Node-package approval card,
  ran after Allow once, and exited 0. The session recorded
  `deepseek-official / deepseek-flash / low`; the workspace contained
  `node_modules/lodash/package.json`.
- Cordis opens and shows its empty state, but no dynamic panel was loaded.
  Plugin update (the market pinned the installed version), local `.tgz` import,
  and plugin behavior after an engine restart were not tested.

The rebuilt APK is `build/DSH-Geek-single-v33-pnpm-plugins.apk`
(SHA-256 `cce832910c96c0c9343d9982f97c7cae04ef23ec58307e80b70ef314cce35465`,
versionCode 33). See the [v33 receipt](tests/v33-plugins-pnpm-guest.txt) for
the exact phases, session ID and remaining gaps.

## v34 official Web and official plugin check

v34 reuses the v33 APK. The acceptance priority is now official DSH plugins and
official DSH features; community "Made for DSH Geek" plugins are deferred.

- The official market section currently has one plugin,
  `@ccch1mneyyy/dsh-media` 0.3.1. Its package requires DSH
  `0.2.1-rc.4 || 0.2.2-rc.1`; the installed engine is `0.2.2-rc.5`. The
  details page shows "Incompatible with this DSH" and no install was forced.
  The frontend has no version-exemption action for this case; the engine has
  exemption primitives but the native page does not surface them.
- From the native chat drawer, "Switch to Web" opened the official DSH Web UI
  in the WebView on the same session. The page rendered Chat/Trajectory, the
  existing turns and the composer at 720x1280. Sending
  `Reply only WEB-V33-OK` from the Web composer returned the exact
  `WEB-V33-OK` in 2 seconds; the session then had 4 turns / 7 steps and the
  model remained `deepseek-official / deepseek-flash / low`.
- The WebView console logged two nonfatal TypeErrors, but the page and the
  model turn worked. The app was returned to native mode through the stored
  `ui.mode`; the in-app return control was not exercised.
- This supersedes the v20 blank/clipped Web result for the local phone flow.
  SSH/Remote Web, external browser access and wide layouts remain untested.

See the [v34 receipt](tests/v34-official-web-guest.txt).

## v35 local workspace file download

v35 rebuilds the Android frontend only; the Flutter AOT and `install.bash` are
the same as v33. It fixes the native file actions in the Termux-host mode.

- The v33 Files tab showed a workspace file and its text preview, but
  More actions > Save to Downloads failed with “File not found” and wrote
  nothing to `Download/DSH-Geek`. `GuestFiles.resolve` only understood the
  legacy PRoot rootfs and `/sdcard`; the Termux engine returns physical paths
  under `/data/data/com.termux/files/...`. This Android build also keeps
  `/data/data` and `/data/user/0` as distinct bind-mount spellings.
- The Geek + Termux branch of `GuestFiles.resolve` now accepts a canonical
  file under the app’s private files (either spelling) or shared storage.
  Symlinks may not escape those roots; missing files and directories still
  fail closed. The legacy PRoot/tawc resolver is unchanged.
- After an in-place v33-to-v35 upgrade, Files tab -> `package.json` ->
  More actions -> Save to Downloads wrote
  `/sdcard/Download/DSH-Geek/package.json` (48 bytes, exact JSON). The same
  session, engine and pnpm/plugin state were preserved. Open/Share, editing,
  PDF/media preview and SSH/Remote were not re-tested.
- The official `/export` flow was exercised on v33 before this upgrade:
  Save to Downloads wrote a 23,328-byte ZIP with one `session.v4.jsonl`
  (83 lines) containing the pnpm command and the WEB-V33-OK turn. v35 did not
  change the Dart export path and was not used to re-run it.

The rebuilt APK is `build/DSH-Geek-single-v35-local-files.apk`
(SHA-256 `08402793ea8d90ea8d9b3bf69ef1e45bed85075e2ab45a40dd80f22327da47a5`,
versionCode 35). See the [v35 receipt](tests/v35-local-files-guest.txt).

## v36 official SSH host and environment launch commands

v36 tests the app's official SSH host path against a separate host and rebuilds
the Dart AOT for one launch-command fix.

- On Armbian 26.11.4 (ARM64 RK3588), Node 24.23.0 and official
  `@deepseek-ai/dsh` 0.2.2-rc.5 were installed under `/opt/dsh-remote`. The app
  added a managed SSH host (`root@192.168.31.222:22`), trusted its ED25519
  fingerprint, started the remote `dsh --profile web`, opened the tunnel and
  switched the chat to it. The remote log listed two DeepSeek models.
- `Reply only SSH-V36-OK` returned exactly `SSH-V36-OK` in 1.2 s. Switching
  remote -> This phone (local engine stopped) -> remote kept the remote session
  and reconnected.
- The first attempt failed because the app ran `nohup $launchCommand ...`: a
  custom `DSH_HOME=... dsh --profile web` made `nohup` look for a program named
  `DSH_HOME=...`. The app showed `"... not found on the host"`. The fix wraps
  the command as `nohup env $launchCommand ...`; a unit test covers it. The v36
  APK then started the natural `DSH_HOME=/root/.dsh-test dsh --profile web`
  command and returned `SSH-V36-FIX-OK` in 0.8 s after a restart.
- The Dart kernel was built on a glibc ARM64 host, snapshotted with the Android
  ARM64 gen_snapshot, and packaged through the prebuilt-AOT Gradle step. The
  Flutter AOT hash is no longer the v33 one; `install.bash` is unchanged.
- DSH Remote relay/QR, remote Web, private-key auth, host-key changes and
  reconnect after a network drop were not tested.

The rebuilt APK is `build/DSH-Geek-single-v36-ssh-env.apk`
(SHA-256 `f0dc0abcd7fb474baa1bcca97a51b6d03bfca494f6416492d894e623f79dac48`,
versionCode 36). See the [v36 receipt](tests/v36-ssh-host-guest.txt).

## v37 DSH Remote relay, remote Web, backup/restore and sharing

v37 keeps the v36 SSH host support and adds acceptance against a self-hosted
DSH Remote setup on the same Armbian/RK3588 host. The minimal Relay Server and
`ds-harness-remote` 0.6.9 were used only as test infrastructure; the app signed
in with a test account and pinned host identity `1210 99C2 8930`. The app first
showed `LAN · armbian · Remote`, then `Relay · armbian · Remote` after the host
enabled `forceRelay`. A clean `Reply only RELAY-37` returned exactly
`RELAY-37` in 1.3 s / 1 step / 13.3K tokens. SSH DSH Web returned
`WEB-SSH-37`; the minimal self-hosted server does not provide the Remote Web
tunnel, so that path remains unverified for DSH Remote.

On the same host, `WEB-SSH-37` was backed up and restored into `root` as
`session-9faf84eb-3f6e-4470-978b-aef0f364f590`; after forcing Relay,
`Relay-37 reply request` was backed up again. The v37 UI fix hides the unusable
workspace selector when the active host is SSH/local and keeps the existing
phone backups visible.

Sharing was exercised end to end: card PNG (1,170x1,082, 664,040 bytes),
`.dshgeek` (417 bytes), HTML (88,967 bytes), Markdown (158 bytes), a 30-day
encrypted go.chimneys.ai link whose ciphertext was decrypted locally with the
fragment key, replay preview, Android VIEW import, and `Continue chat` into a
new native conversation. The `/export` ZIP from v33 remains valid; config
sharing and link deletion/expiry are still pending.

The v37 kernel was rebuilt from the current worktree, snapshotted with the
pinned Android ARM64 gen_snapshot, and packaged through the prebuilt-AOT Gradle
step (donor SHA-256 `ea16dcb5…f3444`).

The rebuilt APK is `build/DSH-Geek-single-v37-remote-backup.apk`
(SHA-256 `851d185d1a3cb697fa417023c70edc3240cdb6cf6a60cad14ce50712d55d34e1`,
versionCode 37). See the [v37 receipt](tests/v37-remote-backup-share-guest.txt).

## v38 Termux OpenSSH remote hosts

v38 replaces the Geek Remote page with a small SSH-host launcher. The page
lists only saved SSH hosts, with Add/Edit and no live status, account card,
DSH Remote relay, session backup, auto-connect or native remote chat. Tapping a
host runs the app prefix's own OpenSSH with an app-managed known_hosts and
askpass helper, starts or reuses the remote `dsh web` through the existing
bootstrap script, opens a local forward and loads the official DSH Web in the
existing WebView. Closing the page kills the local ssh process; the remote dsh
process keeps running and is reused next time. `provision/install.bash` now
installs `openssh` explicitly.

Verified on the RK3588/Armbian host: the new page showed only
`RK3588-test / root@192.168.31.222`, the first-connect dialog pinned
`ED25519 SHA256:wHPk3Dk2VgTEbvZ4VX9C89bYTWeQXv0LAfdXTjwq0Mg`, and the DSH Web
loaded fully through a password-askpass Termux ssh tunnel. Back closed the
tunnel and removed the temporary directory; the remote dsh stayed alive and the
next tap reused it. Geek mode also hides the old SSH/relay rows in the host
sheet and forces the local host at startup, so an older native remote choice
cannot return. Private-key authentication, non-22 ports, key rotation and
network-loss reconnect were not exercised by design.

The rebuilt APK is `build/DSH-Geek-single-v38-termux-ssh.apk`
(SHA-256 `003105130e754a95e68ee045980f8574e8cf1ac23acc7c89993cf118c2b3a228`,
versionCode 38; donor `b36021d37d0e6f18503598d9106881acb583ff621dacb2cba1a43efeba6bdf01`).
See the [v38 receipt](tests/v38-termux-ssh-host.txt).

## v39 Termux sessions beside AI chats

v39 makes Termux a first-class kind of session in the drawer. 新对话 (from the
drawer or an open conversation's header) now asks between AI 对话 and
Termux 会话. A Termux session is a blank Host Session tagged on this phone; the
drawer shows it beside normal chats with a terminal glyph, and selecting it
opens the terminal pane instead of the chat. Both kinds share the same Host
session list, folders, pinning, titles and day groups. Blank-session filtering
skips tagged Termux rows, so they remain visible without an AI turn. The
terminal pane is the existing multi-tab PTY page, embedded in the home shell so
the sessions drawer stays one key or swipe away; the terminal keeps running
when switching to a chat and reattaches on return. Permanent deletion forgets
the local marker; engine restart restores the row and opens a fresh shell.

Verified on Android 15/API 35: created `Termux 1` and `Termux 2` from both
entry points, ran `pwd` in a bash tab
(`/data/data/com.termux/files/home`),
switched to the existing AI chat and back from the drawer, confirmed a new
Termux session starts at the Termux `$HOME`, and after a force-stop/relaunch
saw the restored Termux row, the offline engine state and a fresh shell after
Start engine. See the
[v39 receipt](tests/v39-termux-sessions.txt).

The rebuilt APK is `build/DSH-Geek-single-v39-termux-sessions.apk`
(SHA-256 `4e3e53a4bd5bd516fb33893c94071e4fc95db1464e1cb418b9c22ba8cdba0df5`,
versionCode 39; donor `a8232283c3aa55ceb7882ab0dcca010a7ae1dd8f1f6bd3ddb11bf8f952acfd8e`;
libapp.so `42fccadaf810d03a73d741b743494347c3b39bf1444a4f42773c2e7321415fa6`).


## v47 offline core and first-run reliability

v47 embeds the pinned DSH engine tarball and addon archive in the APK, so a
clean install no longer depends on github.com/user-attachments. `build.py`
writes `assets/single-apk/artifacts/dsh.tgz` (SHA-256
`c8adea8c9f1f766d6b03be88ab0319d104eba62a0d01039e36293b3cff77a107`) and
`addons.zip` (`00a2a6fff966c3e19a83760a76c2fad2a92c513c78b5a71b3547f90b0b38ed1c`)
into the APK. `ProvisionRuntime` copies them to
`$PREFIX/tmp/local-artifacts` before `install.bash`, which already verifies both
digests and uses them instead of the GitHub URLs. The APK is 467 MiB; Termux
packages still come from the TUNA mirror, and the pinned npm peer packages are
still fetched from the registry. The two artifacts live under
`single-apk/artifacts/` and are intentionally not tracked; `build.py` checks
their exact SHA-256 before packaging.

A truly clean first run also needs `~/.local/share/dsh-geek` to exist before
Flutter writes the app-owned `cordis.patch.yml`. The v47 builder makes
`TermuxEngine.enabled` create that directory; without it a fresh install failed
with `PathNotFoundException: .../cordis.patch.yml.tmp` before provisioning.
The installer also changes plugin-manager lookups from
`--config.fetch-retries=0` to `--fetch-retries=0`, because pnpm view delegates
to npm on this image and npm rejects the former form.

Clean-install check on test1 with GitHub blocked at the network namespace:
`repository -> package upgrade -> runtime packages -> artifacts -> android
patches -> runtime check -> publish -> complete` from 16:41:04 to 16:43:55
(171 s), 2.2 GB prefix, then `This phone / Running`. The embedded artifacts
were present and no GitHub download was made. See the
[v47 receipt](tests/v47-offline-core.txt).

The rebuilt APK is `build/DSH-Geek-single-v47-offline-core.apk`
(SHA-256 `42ceff44dc6309031df50259ed3611a93f1aa6494d5084754bb4fffa53ca40ba`,
versionCode 47).

P1 checks on the same image: a local `.tgz` import installed a plugin and the
engine restart kept it; the session log recorded six streaming text chunks;
blocking the engine port for three seconds mid-stream still ended the same turn
with the complete answer in 5.3 s; Agent Team created and listed a shared task
through model tool calls; and installing a bundle from a local registry worked.
After the npm-view flag and one-element-array fixes, the local registry update
moved a test bundle from 0.0.1 to 0.0.2 and reported applied. A public-registry
update and a real model-driven teammate assignment remain open.

## v53 official Harness mark and DSH Geek identity

v53 replaces the in-app DSH Geek blue whale with the official DeepSeek Harness
whale on the drawer lockup, the settings footer, the About and licence tiles,
the launch screen, share cards and the themed-icon preview. The four desktop
icons keep the Go-style picker shape but now draw the official mark in light,
night, frost and ink variants; the dark variant follows the active launcher
alias. The About page is titled 关于 DSH Geek, drops the DSH Geek author and
personal-profile rows and the star row, and adds one 社区版 row linking to
`https://github.com/1069982559/DSH-Geek`. The Go slogan is hidden; the native
backend and offline UI are unchanged.

Test1 installed v53 in place over v52 (`Success`) and reported `1.7.1 (53)`.
The drawer showed the official mark with `DSH Geek`; Settings ended with the
official mark; About showed only version, update controls, licences and the
DSH Geek repository; Theme showed 官方/夜幕/霜白/墨 official tiles, and picking
夜幕 changed both the preview and the launcher entry. Both launcher entries
showed official marks. See the
[v53 receipt](tests/v53-official-harness-brand.txt).

The rebuilt APK is `build/DSH-Geek-v53.apk`
(size 485,722,807 B; SHA-256
`2c36e2c8f331a5dd809e9439659b787cbd147c7599e6ded4e818ecc712b6abbb`,
versionCode 53; libapp.so
`3f597ffc5ed1a5f63af00a18ca1342811ed1c0d5bbb6d3c6b8cd3fc476c0482b`;
same guest signer).

## v55 dsh-termux 0.3.0-rc.2-termux.2

v55 replaces the backend with `dsh-termux` 0.3.0-rc.2-termux.2, which fixes
the JSONL session publication patch from termux.1: the Android branch calls
`rename` but did not import it from `node:fs/promises`. `patch-dsh.mjs` now
adds the import, `verify-package.mjs` asserts it, and native modules are
unchanged from termux.1. `dsh-attachment-local` is unchanged, so the launcher's
attachment preload hash stays the same.

The Geek provisioner now pins `0.3.0-rc.2-termux.2`, checks the termux.2
tarball digest and verifies the JSONL `rename` import (the sed workaround is
gone). `ProvisionRuntime.EXPECTED_ENGINE` is updated and build.py is versionCode
55 / `1.7.3+55`.

Termux smoke on the Android 12 device passed (`smoke-termux.mjs`), and a direct
`JsonlSessionPersistence.materializePosix` test published a session log on
Android with `rename`; the termux.1 module fails at that call. Test1 upgraded
v54 in place to `1.7.3 (55)`, completed provisioning in about 17 s, reported
`dsh-termux:0.3.0-rc.2-termux.2`, left no old-engine backup, and showed
新对话 · 本机 with a green running dot. See the
[v55 receipt](tests/v55-dsh-030-termux2.txt).

The rebuilt APK is `build/DSH-Geek-v55.apk`
(size 403,024,483 B; SHA-256
`4aaddc88c80741c8adae34dffbf5062c1802407bfabe9bcffefb045b2618a7ed`,
versionCode 55; libapp.so
`3f597ffc5ed1a5f63af00a18ca1342811ed1c0d5bbb6d3c6b8cd3fc476c0482b`;
same guest signer).

## v54 dsh-termux 0.3.0-rc.2 backend

This intermediate build bundled termux.1; v55 above supersedes it with termux.2.

v54 moves the bundled backend from `dsh-termux` 0.2.2-rc.5 to
0.3.0-rc.2 (built from `@deepseek-ai/dsh` 0.3.0-rc.2 by
`1069982559/dsh-termux`). The Flutter AOT is unchanged; only the provisioner,
the seam and the artifact change. The 0.3 tarball already contains node-pty,
koffi and the Android `node-addon-system` build, so the separate `addons.zip`
and the third-party addon pins are gone.

The seam is regenerated from the dsh-geek `engine-030` port: the nine deletion
patches are rebuilt for 0.3, attachment publication and JSONL publication fall
back from `link(2)` to a synced rename, the config editor gains
`dshGeekAsyncChange`, `canWrite` and an awaited `change` with a fiber identity
recheck, `tool-cordis` treats `cordisInspect` as optional, and the restricted
bridge exposes inventory, occupancy, native UI/stream, plugin-config,
session-deletion and workspace-write.

`provision/install.bash` replaces an engine of a different version in place
(backing it up as `.dsh-termux-old.$$` until publication succeeds). Runtime
packages are `nodejs-lts util-linux` without an exact pin because the Termux
repository moved from 24.23.0 to 24.24.0; the installer requires
`v24.*:android:arm64:137` and the engine's `^24.22.3 || >=26.13.1` range. It also
patches the five-argument tool-bash approval helper, both Android
subprocess-local branches, and the JSONL `rename` import.

Test1 upgraded v53 in place to `1.7.2 (54)`. After clearing stale
`/data/local/tmp` artifacts the install reported `Success`; the first launch
upgraded Node to 24.24.0 and exposed the exact-pin failure, which the relaxed
pin fixes. The next launch ran repository -> package upgrade -> runtime
packages -> artifacts -> android patches -> runtime check -> publish ->
complete in about 36 s, reported `0.3.0-rc.2-termux.1`, removed the old engine
backup and left the node process running. The drawer showed 本机 · 运行中,
插件 listed Cordis and `@dsh-geek/update-test` 0.0.2, and 模型 loaded MockPhone
(OpenAI 兼容, available) and saved its edit form back to the detail page. The
local seam smoke covers workspace write 200, stale 409, outside 403 and
delete 200. See the [v54 receipt](tests/v54-dsh-030.txt).

The rebuilt APK is `build/DSH-Geek-v54.apk`
(size 403,024,483 B; SHA-256
`302716c8d87560b2040a0db30cea43c458480068e914a57c6fca2b6c6a040de8`,
versionCode 54; libapp.so
`3f597ffc5ed1a5f63af00a18ca1342811ed1c0d5bbb6d3c6b8cd3fc476c0482b`;
same guest signer).

## v52 community name, official icon and repository updates

v52 keeps the v50/v51 cleanup: removes the settings entry points for AI permissions, phone control, the pet
overlay and the Whale Island 3D cabin in the Geek build, and removes their
native accessibility/overlay components from the installed manifest. The open
conversation now shows its model and current work permission under the composer
glass instead of the header; tapping either opens the existing model/permission
sheet. A new chat shows the same model/permission row; its empty-state row now
only has Agent 预设. Session detail no longer repeats Model/Effort/Permission.
The ＋ panel keeps 计划模式 and drops the duplicate permission row. The launcher label is DSH Geek and both launcher entries use the official DSH harness whale icon. The packaged APK drops the pet and Whale Island asset trees. In-app updates use this fork's GitHub Releases (`1069982559/DSH-Geek`) with automatic checks enabled. Backend remains native Termux with no PRoot or virtual layer.

The DSH Geek remote session-backup page and its search entry are removed, and
Geek no longer offers 「分享配置」 from Privacy, 全部功能 or settings search;
backup is left to the official DSH plugin channel. DSH Remote/relay UI was
already replaced by Termux OpenSSH in Geek.

Test1 installed the v52 APK in place, reopened the existing Mock session, and
showed `模型：Mock Tool，思考深度中` plus `本对话的权限：工作区内修改`; both pills
opened their sheets. A new chat showed the same row and its permission picker.
Settings, ＋, About and Privacy were checked after the removals. The Dart AOT was rebuilt
for this source (kernel on RK3588, phone gen_snapshot). See the
[v52 receipt](tests/v52-community-updates.txt). Non-Geek builds keep the legacy composer,
session detail, settings entries, profile share and auto-update switch.

The rebuilt APK is `build/DSH-Geek-v52.apk`
(size 486,316,727 B; SHA-256
`029625d4e09ee7b214813b7ea4f3a98d97744941ab0018c628c50366f74e8de0`,
versionCode 52; libapp.so
`f2a26eb4f73e61269bdd43636c9aa5bd81e65b1ee026144605bff19b63e9b5e3`;
same guest signer as v48).

## v48 P2 acceptance and launch environment

v48 is the P2 acceptance build. It keeps the v47 AOT and artifacts and changes
only the embedded Termux launcher: at engine start it reads
`<workspace>/launch.env` (created or edited from Files), accepts
`KEY=VALUE` lines after `#` comments, and ignores malformed keys plus the
reserved `HOME`, `PREFIX`, `PATH`, `SHELL`, `TMPDIR`, `TERM`, `DSH_HOME`,
`DSH_AGENTS_HOME` and `DSH_TELEMETRY_DISABLED` names. A test file with
`P2_LAUNCH_ENV=READY-48` was visible in the engine process environment while
`HOME` stayed on Termux HOME and a malformed entry was dropped.

P2 acceptance covered the `/` and `@` palettes, queue/withdraw/steer/interrupt,
regenerate and reply versions, edit-and-resend, draft persistence and quote;
Markdown/table/code/math and tool cards/trajectory; PNG/PDF/WAV/MP4 previews;
workspace add/group/remove; hosted share link create/delete and an external
receiver; SSH private-key login, host-key change detection and manual network
recovery; auto-start, background turn notifications and OEM guidance; and a
real Xiaomi Android 15 root-backend/ADBKeyboard phone-control run. See the
[v48 P2 receipt](tests/v48-p2.txt) for exact messages, fingerprints and open
follow-ups.

The rebuilt APK is `build/DSH-Geek-single-v48-launch-env.apk`
(SHA-256 `ce11b65e3c52217bbd0dc4ccbf58da58c29d8f432f003e6d9a0f347ac6a32cd2`,
versionCode 48; same guest signer as v47).

## v46 native plugin configuration form

v46 fixes the v44/v45 plugin configuration form on the single APK. The v45
`seam.tar.gz` shipped `plugin-config.js` without its `config-source.js` sibling,
and the official `dsh-config-editor` had neither the bridge's async `edit`
contract nor its `dshGeekAsyncChange` gate. As a result, the bridge listed the
phone-control entry but every read returned `host-unavailable`, and even a
served form would have been read-only.

The new seam includes `config-source.js`, a patched `dsh-config-editor` that
awaits the bridge's change callback, and the bridge fallback for hosts that do
not implement `canWrite`. `ProvisionRuntime` now checks an existing engine for
these files and extracts them from the new seam before the first launch, so an
in-place v45 upgrade is repaired without clearing app data. Fresh provisioning
installs the same seam.

On test1, a v45 guest upgraded in place: the repair added `config-source.js`,
replaced the config editor, and the existing phone-control bundle then exposed
Plugins › 手机控制 › 设置 with Backend/Adb host/Adb port/Adb pair port fields.
Choosing `root` and applying wrote `backend: root` into the profile
`cordis.patch.yml`. `Adb pair code` stays read-only because the plugin declares
it as a secret without a credential binding.

The rebuilt APK is `build/DSH-Geek-single-v46-plugin-config-form.apk`
(SHA-256 `0a6734435619158c7c719c0085fd78cb9a187185dee47e94b658e6ed747f48d9`,
versionCode 46; donor `9ac3efea8c58a9f21b29dd5095149ea3444190e8fd3b3ad093fccdee15c0da9d`;
libapp.so `aa7f634d804525a2c67329cb54c90037057962a5ac9568668648b866effbddfd`;
app.dill `b51cb5aae1640d82e115c8ac0ae5f13f5debf4cf50f074145f51ca78bd0243fe`;
engine.zip `c7fc2b2e8ab1d2b8a47840e5bd1ab64ed5b9ae44b890ca86c2b257cba81b3068`;
seam.tar.gz `32f45e25efdc4b79a9d6ccd0f6a90c8b7128f50a4f1835fe0ed418c2e311ce8b`).
See the [v46 record](tests/v46-native-config-form.txt).

## v45 Cordis dynamic plugin switch

v45 adds a local-only "Cordis dynamic plugins" master switch to Plugins,
default off. The app owns `~/.local/share/dsh-geek/cordis.patch.yml`; the Termux
launcher always passes it as a `--patch` overlay. While off it disables
`cordis-host-runner`, `cordis-inspect-providers`, `cordis-client-runner` and
`ui-cordis`, and replaces the shipped Cordis agent preset with the same preset
without its `tool-cordis` child. While on the file is `[]`. The overlay is kept
out of the profile's own `cordis.patch.yml`, so DSH Web settings and Last Known
Good snapshots do not fight the switch. Toggling restarts the local engine after
a confirmation; remote SSH/relay hosts are left to their own DSH Web and do not
show the switch.

The rebuilt APK is `build/DSH-Geek-single-v45-cordis-switch.apk`
(SHA-256 `23fb13b5eabceae8d10a8941afff87b853309597afeaf0f8166afe61408deb21`,
versionCode 45; donor `9ac3efea8c58a9f21b29dd5095149ea3444190e8fd3b3ad093fccdee15c0da9d`;
libapp.so `aa7f634d804525a2c67329cb54c90037057962a5ac9568668648b866effbddfd`;
app.dill `b51cb5aae1640d82e115c8ac0ae5f13f5debf4cf50f074145f51ca78bd0243fe`;
engine.zip `c7fc2b2e8ab1d2b8a47840e5bd1ab64ed5b9ae44b890ca86c2b257cba81b3068`;
seam.tar.gz `a137d2e342e999964351d416f13b9f6d7291cf77831108726560e008b0c39c56`).
See the [v45 record](tests/v45-cordis-switch.txt).

## v44 native plugin UI opt-in

v44 restores the dsh-geek native plugin protocol in the single APK without
turning it on by default. The restricted bridge again advertises
`native-ui` and `native-stream` and ships them in `seam.tar.gz` (the single
APK installs the seam, not the engine.zip bridge); `lib/native/*` and
`lib/usage.js` are included. Companion, phone ownership and speech routes stay
out. Provisioning now tries the Tsinghua TUNA Termux mirror first, falls back to
packages.termux.dev, and keeps a 300 s apt timeout with five retries. A fresh provision is
required: an in-place upgrade keeps the existing `$PREFIX/lib/dsh-termux`
runtime by design, so a v43 guest continues with the old bridge until it is
reprovisioned.

Plugins now starts with one Cordis row that opens DSH Web and a native UI
switch. The switch is off by default, persisted, forced off in Safe mode, and
the per-plugin/per-surface switches still apply. The native Cordis page is gone
from All Features. Web islands are capped at one live instance, hidden for five
seconds and closed when the app backgrounds.

The rebuilt APK is `build/DSH-Geek-single-v44-plugin-ui.apk`
(SHA-256 `61c1baa406a818e8b8b75e9e5a2a5709e6c250252aa195f92ca7aa17e5c92508`,
versionCode 44; donor `00d6041a4c26c571fe8f53cd8e882fdb1ad46d58ce80ac919c0822b7c1eaacb4`;
libapp.so `e29e33640ffa7e35e6a1ca849a8428c8acf5f2103ad21a874d94565317c7ffe`;
app.dill `4eede82ba677ecd92589a25dae67bbc155fab8aa9f109f425044e3e3c5e88968`;
engine.zip `c7fc2b2e8ab1d2b8a47840e5bd1ab64ed5b9ae44b890ca86c2b257cba81b3068`).
See the [v44 record](tests/v44-native-plugin-ui.txt). The test guest's fresh
provision stalled on the Termux mirror, so the v44 bridge is verified from the
packaged engine and Flutter UI tests, not yet by a real dshGeek panel on test1.

## v43 Agent Team, file editing and plugin updates

v43 makes the four deferred core items usable on the single APK.

Agent Team now turns on the built-in `agentTeams/setEnabled` service from the
Team page when the historical experimental bundle is not installed, then
refreshes the live projection. The page no longer reports a host without a
team as having nothing to press.

The Files browser can create folders and edit fully loaded text files. Saves
use the authenticated bridge route `POST /dsh-geek/v1/workspace/write` with an
exact version and a workspace boundary; a stale file returns 409 and an
outside path 403. PDF, image, audio and video previews now fall back to the
engine byte API when a Termux path is private to the Termux app.

Plugin updates use `pluginManager/updateBundle`, so compatibility is checked
before anything is removed and an HMR failure restores the old copy. A
build-script block still needs an explicit approval and then uses the legacy
replace path because `updateBundle` has no `approvedBuilds` option. `.tgz`
imports now resolve the Termux DSH home (`$HOME/.local/share/dsh-geek/engine`)
instead of `/root/.dsh`.

Termux rows gain 置顶, 移到文件夹 and 多选 from the long-press sheet. Pinned or
filed rows move into 置顶/folders; 归档 is disabled for a selection containing
a live PTY so a hidden shell cannot outlive its row.

Verified on Android 15/API 35: fresh provision installed the updated bridge,
`workspace-write` appeared in capabilities, a text save returned 200, a stale
version 409 and an outside path 403; the UI saved `one\ntwoX`; long-press 置顶
moved a Termux row under 置顶 with 「已置顶」. See the
[v43 receipt](tests/v43-agent-team-files-plugins.txt).

The rebuilt APK is `build/DSH-Geek-single-v43-agent-team-files-plugins.apk`
(SHA-256 `bf78763938861b4b3280c8c055d3c92060a8b2b3ce26ed9140edfcef45b8c427`,
versionCode 43; donor `ac782d4afd1e82bef00a8cee0c00651375eb8fd688653af67f6f263fc18a384c`;
libapp.so `702eb4773fc1920c57385c3e5ccf828742cf30bdd7edd40f3b8dbbb003b45a50`).

## v42 local Termux deletion seam

v42 ports the dsh-geek session-deletion runtime seam to the installed
`dsh-termux` engine and installs the restricted dsh-geek bridge with the
`session-deletion` capability. A fresh provision applies
`single-apk/seam.tar.gz`: patched persistence/agent-loop/schedule/query/
workspace/storage files, the `dsh-geek-deletion.mjs` companion, the bridge
package, and the bundle patch row.

The rc5 seam drops the rc1-only `parentAgent` assertion and retries tombstone
publication with rename when Android denies hard links. Termux delete now
calls `POST /dsh-geek/v1/sessions/delete` after closing PTYs, so the blank Host
record is really removed and tombstoned; only an unsupported or failed Host
falls back to the hidden archive. The archive page's permanent-delete path
uses the same capability, so it is no longer disabled on this host.

Verified on Android 15/API 35: fresh provision installed the bridge/seam,
`GET /dsh-geek/v1/sessions/deletion` returned `supported:true`, a blank session
deleted with `{"deleted":true}`, and the UI Termux row delete showed
「已删除「Termux 1」」 with no archive entry. See the
[v42 receipt](tests/v42-termux-delete-seam.txt).

The rebuilt APK is `build/DSH-Geek-single-v42-termux-delete-seam.apk`
(SHA-256 `a1ce050f4369ff97ca2bab47dbd351e0d9c97285fb9f3c345aa369567eff4dfc`,
versionCode 42; donor `5e5d7cb76545d72871ee6c64f6420ca9480d31773543bd6c5ca7863df88df4cb`;
libapp.so `0ff0b0946fbcf40e3ebb98b516461512544b8f087733795e58610927ccb16e6b`).

## v41 archive-only AI deletion, direct Termux delete

v41 separates the two session kinds' deletion rules.

AI conversations no longer expose permanent deletion from the active list.
A row's action sheet now ends at 归档, and the multi-select bar has exactly
移到文件夹, 置顶 and 归档. Permanent deletion stays in the archive browser:
open 已归档, pick a chat, then 恢复并打开 or 永久删除. This keeps archive as
the first, reversible layer and makes deletion a second, explicit step. A
Host without the deletion seam still disables that row with the existing
explanation.

Termux sessions do not enter the archive. Their row action sheet now says
删除会话 instead of 结束会话; confirming stops the running commands by
closing every PTY, removes the local marker and returns to 新对话. Typing
`exit` does the same. The Termux section disappears when the last session is
gone. Because the local Termux Host still has no permanent-deletion endpoint,
the blank Host Session is archived hidden rather than left visible; no
archive or restore entry is offered for Termux.

Verified on Android 15/API 35: active AI sheet and bulk bar have no delete,
archive still offers restore/permanent delete (disabled on this Host),
Termux delete removes the row and PTY, and `exit` returns to 新对话. See the
[v41 receipt](tests/v41-archive-delete.txt).

The rebuilt APK is `build/DSH-Geek-single-v41-archive-delete.apk`
(SHA-256 `35ba537f05a75628fb1ce5f4708e1726d9f36b04af99374b097d3b129c920169`,
versionCode 41; donor `c4b97d1157e6ad4fabec465ec818ad8c67beda1b61ea30787db31faf95d3f3a8`;
libapp.so `d57ffda5c1615d60f8db86b0305744d547f4a37b39b802f7d4efd47033f5103b`).

## v40 Termux sections, one PTY, exit/end

v40 replaces the mixed chat list with two collapsible drawer sections once any
Termux session exists: `Termux 终端` and `AI 会话`. A phone that never used a
Termux session keeps the old list unchanged. Each Termux session now owns
exactly one PTY: the terminal page has no tab strip and no `+`, and legacy
extra tabs are closed on open. Typing `exit` in that shell, or long-pressing the
row and choosing `结束会话`, closes every PTY for the session, clears its local
marker, removes the row and returns to 新对话. The termux row action sheet has
no archive/share/permanent-delete entry. The blank Host Session is archived
internally so the unsupported Host deletion seam is never faked; without the
marker it stays out of both the drawer and archive list.

AI rows keep the official DSH actions, including archive and permanent delete.
Permanent delete remains disabled on this Termux Host because
`/dsh-geek/v1/sessions/deletion` is not installed; archive stays available.

Verified on Android 15/API 35: the two sections and both collapse states, one
PTY without tabs, `exit` removing the row and returning to 新对话, the
long-press-only rename/end sheet, and the final header disappearing when no
Termux session remains. See the
[v40 receipt](tests/v40-termux-sections.txt).

The rebuilt APK is `build/DSH-Geek-single-v40-termux-sections.apk`
(SHA-256 `e9e7ad450b5afe04fa5a3aaa8c5f04ed41c34f969734a2d305b58ec7777b1fc0`,
versionCode 40; donor `abf3336ba3d111ecb4e0b075b89016e4a06f9bc4538001881a05cb3d82e42e2f`;
libapp.so `946a5cfc77edc4e121bf0ecd017433f7e080944fff1ee8423ee8aab70c131c79`).

## DSH core priority and Termux-native mapping

From 2026-12-10 acceptance priority is the official DSH engine/protocol itself
rather than DSH Geek branch frontend extras. **Official DSH**
(`deepseek-ai/deepseek-harness`, `@deepseek-ai/dsh` 0.3.0-rc.2) is the upstream
baseline; the pinned upstream checkout (see `export/upstream-revision`) is the community frontend
source and side branch, not upstream. [dsh-core-matrix.md](dsh-core-matrix.md)
records the core chat, session, workspace, files, tool/approval, model, skills,
subagents, automation, plugin, Web/remote checklist and the PRoot-to-Termux
mapping. The single APK already replaces the PRoot Ubuntu runtime with the
Termux prefix and Node, and replaces PRoot hard-link emulation with the v20
copy/no-clobber publication. v22 preinstalls and verifies git, Python, ripgrep,
jq and tmux, mounts the session terminal, and exposes phone storage through
normal app permissions plus `~/storage` links. v65 wraps the official
`dsh-sandbox-local` plugin with the abwrap runner for workspace-write sandboxing
and keeps danger-full-access approval for operations outside the workspace.
v31 closed model switching, thinking depth, last-choice defaults, and custom
OpenAI-compatible channels. v32 closed skill invocation, ordinary subagent
lineage, and automation create/run/edit/history; the experimental Agent Team
board remains empty. Remaining work is plugins/Cordis (with npm/pnpm approval),
official-plugin on-device acceptance, workspace file editing/preview and
backup/restore.

## v65 abwrap sandbox and official-only media

v65 adds a user-space workspace-write sandbox without changing the engine:
`@dsh-geek/native-rpc` ships patched `abwrap` 3.0.4 and its license/notice, and
the geek-native profile points the official sandbox-local plugin at it through
`runnerCommand`. Workspace writes (including from subagent bash tools) work;
writes outside the workspace are refused with a read-only filesystem error.
The Geek build also hides DSH Geek's custom media-generation UI and dedicated
media settings in favor of official tools and the generic plugin configuration
form for the `dsh-media` plugin. See the
[v65 receipt](tests/v56-native-rpc-spike.txt). The rebuilt APK is
`build/DSH-Geek-v65.apk` (SHA-256
`f1f72525fecd5ee91bfe6990cb0f66cb998c2ae008f075f25c5693e168c4a422`,
versionCode 65; `libapp.so`
`1f9b48a1de3b1c93a176c6a5cdd291433d77f4d9117edc008db2aa0b45effd5b`).

## v66 native speech route

v66 keeps DSH Geek's Flutter speech UI (voice input, read aloud, voice call) and
adds the missing transport for the single APK's native stdio carrier. The
`@dsh-geek/native-rpc` plugin exposes `geek/speech/status`, `geek/speech/tts` and
`geek/speech/asr`; inside the engine they use the official `ctx.deepseekAuth`
service (signed-in account first, then API key) to call DeepSeek
`/v1/tools/tts` and `/v1/tools/asr`, mirroring the HTTP bridge's error codes.
The Flutter resolver uses `EngineDeepSeekSpeech` when the carrier is
`NativeHostCarrier`, while HTTP/remote carriers keep `/dsh-geek/v1/speech`.
Engine probe and 122 Flutter speech tests pass. On test1 v66 (signed in) the
read-aloud action played 2.04 s of DeepSeek PCM on AudioTrack, voice input
reached the cloud transcribe route and returned an empty result for the
silent Cuttlefish virtual mic, and the voice call page opened/hung up; real
spoken input and other TTS paths remain unverified. The rebuilt APK is
`build/DSH-Geek-v66.apk` (SHA-256
`900c6b2703650f2d2b882ce59ef9bd0727bd13f6be6c1af389c1649a8c7813f2`,
versionCode 66, versionName 1.7.8+66; `libapp.so`
`9406c93f27f7c2d0b0d21506a3caae9b4ea3a6ba16d758f2c502b15848fc957c`). See the
[v66 receipt](tests/v66-native-speech.txt).

## v67 DSH Geek branding cleanup

v67 removes the remaining DSH Geek branding from Geek builds. A generated Geek
L10n wrapper (`app/lib/l10n/geek_l10n.dart`) rebrands the remaining DSH Geek /
DSH-Geek ARB strings, including the 使用帮助 Ask-AI prompts; the bundled user
guide and support skill now say DSH Geek. The conversation drawer hides the
mode key and companion row, mode startup is forced to 工作, and the onboarding
tavern option, host-sheet companion entry and companion/tavern page links are
hidden or disabled. The 社区 page now links to the official DeepSeek Harness
community (GitHub Discussions, repository and website), the 论坛 tile is
hidden, and the DSH Geek community feed is no longer fetched. Diagnostics use a
DSH Geek heading, `dsh-geek-diagnostics-*.zip` and `Download/DSH-Geek`; native
app strings, gallery album, files directory and guest output path match.
Share HTML/viewer labels and exported image names use DSH Geek, and restored
composer drafts are migrated away from the old name. On test1, the settings,
drawer, Ask-AI prompt, 社区 page, 全部功能 and diagnostics export were checked
in place over v66 with sign-in preserved. The rebuilt APK is
`build/DSH-Geek-v67.apk` (SHA-256
`c1c48f18f96c01876443d965514454257051da7ba59355ebc0a3674fc6cc7ada`,
versionCode 67, versionName 1.7.8+67; `libapp.so`
`4dd02621c87c249dce5574b78dcc467db718d90da4b136ac595a134a5112a243`). See
the [v67 receipt](tests/v67-dsh-geek-cleanup.txt).


## v68 DSH Geek rename

v68 renames DSH Geek's own `dsh-geek` identifiers to `dsh-geek`: protocol
paths/schemas, `dsh-geek-bridge`, `@dsh-geek/native-rpc`, profile and data
directories (`~/.local/share/dsh-geek`, agents, skills) and related UI/tool
names. Official `@deepseek-ai/*`, `dsh-goal*` and upstream references stay
unchanged. The export refresh supports `-` deletion entries and binary
patches. On engine start, legacy `~/.local/share/dsh-geek` is now merged into
an existing fresh `dsh-geek` (created for `cordis.patch.yml`) without
overwriting fresh files, then the legacy directory is removed; test1
preserved the 1100-byte credentials and old sessions across the upgrade. The
rebuilt APK is `build/DSH-Geek-v68.apk` (SHA-256
`d2876efa1c6d5333f50b3b938b4e005556784f91553cf8e1ed91d64329ac8eb2`,
versionCode 68, versionName 1.7.9+68; `libapp.so`
`6502fa8c0c0708d3d7acfa2b3540d1bed2a5b787e4f2021e807405c33ffc945c`). See
the [v68 receipt](tests/v68-dsh-geek-rename.txt).


## v69 remove remaining legacy brand identifiers

v69 removes the remaining legacy brand spellings from the whole project: protocol
manifest/service fields (`dshGeek`), environment variables (`DSH_GEEK_*`),
deep-link scheme (`dshgeek://`), share file extension (`.dshgeek`), MIME type,
Dart/Kotlin identifiers and filenames (`dsh_geek_api.dart`, `DshGeek*`),
native bridge/config/direct-runtime symbols, guide links, generated replay
viewer, site/share and share-worker names, market and examples manifests,
localization ARBs (all now say DSH Geek/DSH directly), and native/iOS/OHOS
resources. Official `@deepseek-ai/*` APIs and `dsh-goal*` remain unchanged.
The seam archive was regenerated with the renamed identifiers; legacy data
migration detects any `dsh-*` sibling profile containing `engine` and merges
it into `dsh-geek` without a literal old directory name. The rebuilt APK is
`build/DSH-Geek-v69.apk` (SHA-256
`ba04da7d3deaddd1ab4754d082b992389a24d2a3dfbfcc99edd699f2e30cbc22`,
versionCode 69, versionName 1.7.9+69; `libapp.so`
`4facdc4c80260e73f23da39cf12d1bbc0c96ac665c7b48667146c769077acf01`). See
the [v69 receipt](tests/v69-brand-removal.txt).

## Post-v65 source alignment: official last-choice defaults

The Geek source patch now removes the DSH Geek fixed-default UI and its
`rememberLastSelection` field handling, following official DSH: switching a
chat's model or thinking effort is saved by the host as the last-choice default
for new chats. The Settings model card edits only that last-choice default and
never switches the current chat's model. No separate APK has been built for
this source-only change yet.
