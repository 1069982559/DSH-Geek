# Flutter host for Termux ARM64

Use the private launchers, not the raw SDK, from any working directory:

```sh
T="$HOME/DSH-Geek/toolchain"
"$T/bin/flutter" --version
"$T/bin/dart" --version
env -u ANDROID_HOME -u ANDROID_SDK_ROOT timeout 40 "$T/bin/flutter" doctor
```

`flutter/` is the SDK root for Gradle's `flutter.sdk`. For a parent-owned build,
use `"$T/bin/host" COMMAND [ARG...]` to run other tools in the same environment.
The launcher retains the working directory and explicitly supplied Android SDK,
NDK and Java home paths. It clears inherited credentials and redirects HOME,
XDG, Pub, Android, Gradle and temporary storage here. This is cache/environment
isolation, not a filesystem sandbox. No Android SDK is included. Flutter's
packaged Git checkout is detached at tag `3.50.1`, so doctor reports
`[user-branch]`. Do not run `flutter upgrade` on this native port.

## Provenance

- [TermuxVoid release and published asset digest](https://api.github.com/repos/termuxvoid/flutter-termux/releases/tags/3.50.1)
- Archive: `downloads/flutter_3.50.1_aarch64.tar.gz`. To recheck it, run
  `(cd "$T/downloads" && sha256sum -c SHA256SUMS)`.
- Flutter framework `ae9b586f34a8443573f82ef57c3bf914a908cbf7`, Dart 3.14.0,
  DevTools 2.61.0. Dart satisfies the app's `^3.13.4` constraint.
- The archive was extracted locally; no third-party installer or global package
  setup was run. The native binaries use Android's `/system/bin/linker64`.
- The SDK includes release `gen_snapshot` binaries for Android ARM, ARM64 and
  x64 hosted on ARM64. Only the ARM64 target binary was smoke-tested (`--version`).

## CLI bootstrap

The first normal Flutter launch resolved the tool's own packages into the
private cache. Generating its app-JIT snapshot exceeded two bounded runs.
The installed snapshot is instead the same CLI compiled to Dart kernel. For
this pinned SDK, after resolving CLI dependencies, it can be regenerated with:

```sh
cd "$T"
timeout 60 bin/dart compile kernel --no-link-platform --no-embed-sources \
  -p flutter/packages/flutter_tools/.dart_tool/package_config.json \
  -o flutter/bin/cache/flutter_tools.snapshot flutter/packages/flutter_tools/bin/flutter_tools.dart
```

The matching `flutter/bin/cache/flutter_tools.stamp` is the framework revision
followed by `:` (empty tool arguments). `logs/version.log`, `logs/dart-version.log`
and `logs/doctor.log` are the host smoke-test output. No upstream project or APK
was built.
