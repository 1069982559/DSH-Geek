# V11/V12 engine fixture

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

Check the reported target version, mode-specific PASS markers, `fixture_cleanup` for backend runs, and final instrumentation code `-1`. A NOTE is diagnostic, not a PASS. Normal backend teardown deletes its temporary directory; an abrupt device/process shutdown is not a verified cleanup. When finished, remove **only** `com.dshtermux.apitest`, never the target app or its data. This export makes no claim about a model response or Flutter frontend result.
