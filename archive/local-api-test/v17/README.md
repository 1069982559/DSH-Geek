# v17 Files smoke

Build from ordinary Termux, from the DSH-Geek repository root. This compiles a
standalone UI Automator dex jar; it does not install or start anything.

```sh
bash local-api-test/v17/build.sh
```

Only after the parent confirms v17 is installed, with the device unlocked and
idle, run:

```sh
python3 local-api-test/v17/run.py --parent-confirmed-v17
```

Requires existing `su` access for Android commands, the official Termux backend
already active in the app process, and its working directory, Node, and external
command authorization already in place. The runner checks the installed version;
it does not install, grant permissions, select an engine, or restart a process.

The test opens the native workspace with `am start`, taps Files, verifies the
Termux root, and enters its own empty directory. The Termux user then creates an
empty marker. The marker must be absent from the cached listing and visible after
Refresh. Tapping the marker must leave the listing visible with no editor, save,
or new-file control. The test navigates up and leaves Files at the root. It never
opens another entry, dumps the hierarchy, or forwards raw Android output.

The workspace must already exist. The app scans at most 100 root entries; if the
fixture is outside that limit the smoke fails rather than moving existing files.
Cleanup unlinks only the owned marker and removes only its empty directory.
