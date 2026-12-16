# Installed v16 Termux chat probe

From the ordinary Termux UID in `~/DSH-Geek/local-api-test`:

```bash
bash v16/build.sh
apksigner verify --print-certs build/v16-termux-chat-tester.apk
aapt2 dump xmltree build/v16-termux-chat-tester.apk --file AndroidManifest.xml
sha256sum build/v16-termux-chat-tester.apk
```

**Wait for explicit parent confirmation of the main v16 installation.** Then:

```bash
su -c 'pm list packages --show-versioncode com.dshtermux'
apk=build/v16-termux-chat-tester.apk
su -c "pm install -S $(stat -c %s "$apk") -" < "$apk"
python v16/run.py --parent-confirmed-v16
su -c 'pm uninstall com.dshtermux.v16test'
```

Install only the tester; do not replace another tester or change permissions. The target must already have permission to run the Termux command, and Termux must accept external commands. Uninstall only if this install succeeded. The runner checks the installed version independently. It invokes `su -c 'am instrument -w -r -e fixture v16-chat-<32 random hex digits> com.dshtermux.v16test/.ChatProbe'` with a locally generated directory name. Do not invoke `am` directly: the runner suppresses raw Android error output and removes the exact empty fixture directory as the Termux UID. No root for filesystem or network access.

The probe loads `io.github.ccch1mneyyy.dsh_app.runtime.TermuxEngine` and `kotlin.jvm.functions.Function2` from the target loader. It invokes `run` directly, not Flutter or the runtime preference path. The callback runs after the real engine's peer proof and unauthenticated/login/authenticated readiness checks. It logs in again over a direct loopback socket and verifies the authority-bound cookie. `directoryPicker/createDirectory` requires the existing `/data/data/com.termux/files/home/.local/share/dsh-geek/root/workspace` parent; the tester never creates the parent. This proves availability, not who originally created an existing parent.

`session/create` requests `standard` with the disposable cwd and no reusable session ID. `/permission read-only` is session-local; `/permission` verifies the effective result (not the user's default). `session/list` must show exactly the returned ID, cwd, blank state and no running turn. The probe archives only the ID returned by create, confirms archive membership, closes its own control and checks for connection refusal on its engine port. **An archived synthetic session record remains** on a successful run. An interrupted create can leave an unconfirmed record; the runner does not guess a cleanup target. An unconfirmed or nonempty directory is not recursively removed. The normal Termux engine home/profile and shared workspace parent are never cleared.

No prompt, model selection, file tool, provider or credential RPC, activity launch, preference write, logcat, or SSE subscription. List and host command replies cover the requested follow alternative. Endpoint refusal is not child-process enumeration or proof of process-group reaping. This is not Flutter UI, provider billing, or OS-level egress verification.
