# Engine and Flutter verification

## v13 Flutter results and release gate

In the installed v13 Flutter UI, the first reply and a second-turn recall check passed in the same chat. In a separate write test, the tester clicked **Allow once** on the matching card; the engine recorded `allowed-once` and the resulting file contained exactly the requested bytes.

**Explicit Decline did not pass in this v13 run.** In the intended decline case, the card disappeared before the tester could click Decline. The engine recorded `allowed-once` and the requested file was physically written. No actor was identified, and the elapsed time does not verify a timer. Use only disposable workspaces; do not use v13 for unattended writes.

On 2026-12-10 the later v20 single APK was exercised in a fresh Android 15 guest. With Workspace write active, the Flutter approval card escalated a shell command; clicking **Decline** produced `approval/decided: rejected`, the tool result reported the rejection, and the target file stayed absent. A separate **Allow once** produced `allowed-once` and exactly the requested 18 bytes on disk. This supplies the matching explicit-Decline evidence that was missing for the single-APK Flutter path and closes this write-approval release gate for that line. The v13 APK itself was not retested; see `single-apk/tests/v20-flutter-guest.txt`.

## Offline pending-approval check

From the repo root, run `node --test local-api-test/pending-approval.test.cjs` with Node 24 and `PREFIX` set to the absolute installation prefix containing `lib/dsh-termux/package.json` and its matching v13 engine dependencies (`0.2.2-rc.5-termux.1`). The test reads the tracked workbench overlay and exercises the backend approval and gateway services in memory. It does not start the engine, contact a model, or write a workspace file.

After 60,001 ms of virtual time the request was still pending, with no decision. Explicit caller cancellation cleared it; a late allow did not revive it. Separate explicit reject and allow cases settled as requested. This tests the backend, not Flutter input or the source of the unexpected grant.

## Standalone v13 regression checks

Run `python3 local-api-test/check-engine.py full-runtime/build/assets/bionic/engine.zip` on a completed payload. It checks ZIP membership and reads the required entries (including CRC verification). Domino's `lib/config.js` is loaded via a relative import in the `turndown` dependency chain: filtering it as a development config can break the standard preset even when the smoke preset works. This check does not restage the runtime or prove session creation.

`local-api-test/standard-create.cjs` is separate from the instrumentation APK. On a compatible, isolated runner with external egress denied, invoke `"$RUNTIME_NODE" local-api-test/standard-create.cjs "$ENGINE_DIR"` with the matching Bionic Node executable, sibling native libraries and a trusted unpacked engine. It starts its own ephemeral loopback server with only the workbench patch and a new temporary home, not the app's running server or saved settings. The engine's fetch preload is a guard, not a network sandbox. No credential, model selection, prompt or UI is part of this check.

The driver registers a temporary workspace, then checks session creation by workspace ID, by a separate cwd, and by an explicit `standard` preset in a third directory. All three must return distinct sessions using `standard`. Only fixed status labels are reported. A passing archive check, protocol stub, or smoke session is not an engine pass; the latter requires `PASS standard_create` against the actual runtime.

## Instrumentation APK

This separate instrumentation APK targets installed engineering builds of `com.dshtermux` with versionCode **11 or 12**, not later versions. It runs in the target app's `:input_probe` process and needs the initialized Bionic payload (`files/runtime/bionic`, bridge 0.4.0) and native executables from that build. It does not install the runtime, drive Flutter chat, or replace the target APK.

## Package

On the build host, provision Bash, JDK, API 34 `android.jar`, `d8`, `aapt2`, `zip`, `apksigner`, and the engineering signer **matching the installed target**. Use an absolute `ANDROID_JAR` path. The default keystore is `g1/build/local-probe.keystore` with alias `probe` and an adjacent `.pass` file. Alternatively set `TEST_KEYSTORE`, `TEST_KEY_ALIAS` and `TEST_PASS_FILE` to local inputs (absolute paths for files). Use an owner-only, single-line password file; the builder expects the key and keystore to use the same password. Do not use a production signer or pass a secret on the command line.

```sh
bash local-api-test/build-export.sh
```

Output: `local-api-test/build/v11-tester.apk`. The build neither installs nor starts it. Its only runner is `V11Live`; the only assets are `v11.cjs` (driver), `v11-guard.cjs` (engine fetch gate), and `v11.yml` (test preset). No saved session, model key or captured response is a fixture input.

## Run Deliberately

Use a dedicated, authorized test device and an engineering profile with no personal data or conflicting tester. Install the tester separately. In an authorized Android shell, start with:

```sh
am instrument -w -r -e mode preflight com.dshtermux.apitest/.V11Live
```

Select other modes explicitly by replacing `preflight`. Do not pass keys in instrumentation extras, dump the UI hierarchy or collect raw logs.

| Mode | Scope and prerequisites |
| --- | --- |
| `preflight` | No saved key or model messages. Checks loopback bridge login, absent credential, session creation/page and event stream. Deny external network at the device boundary if offline execution is required: the test fetch guard is not a network sandbox. |
| `network` | Optional external diagnostic. Makes unauthenticated requests to the official public model-list endpoint using stock and bundled trust; reports categories, not bodies. Not a model turn. |
| `live` | Requires explicit provider/network and cost authorization and an already provisioned app-private engineering credential. Up to two Messages requests for a generated marker and recall in the same engine session. |
| `tools` | Separately opt in to up to two Messages requests. Rejects one proposed write and permits another once, in separate synthetic sessions. Checks call identity, arguments, decision, result and the actual file effect. Blocks post-tool summaries. |
| `allow` | Runs only the one-shot allow case; at most one Messages request. A passing isolated case is not a passing combined `tools` run. |
| `setup` | Separate, visible settings operation, not a backend precondition. On an unlocked test device it can populate an absent Flutter settings key from the existing app-private credential. It can change persistent settings. Requires separate consent; a locked screen or no matching control is not success. |

Backend modes use a temporary app-private home and workspace, an ephemeral loopback engine and synthetic data. Only `live`, `tools` and `allow` read the saved credential for the backend; it is passed through a pipe, not argv. These modes may perform provider model listing in addition to the capped Messages requests. They start their own engine with bundled CAs, so they do not demonstrate that a production launcher or Flutter chat uses the same path.

Check the reported target version, mode-specific PASS markers, `fixture_cleanup` for backend runs, and final instrumentation code `-1`. A NOTE is diagnostic, not a PASS. Normal backend teardown deletes its temporary directory; an abrupt device/process shutdown is not a verified cleanup. When finished, remove **only** `com.dshtermux.apitest`, never the target app or its data. These backend runs are not evidence of a Flutter frontend result.
