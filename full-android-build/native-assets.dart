import 'dart:convert';
import 'dart:io' as io;

import 'package:flutter_tools/src/build_system/build_system.dart';
import 'package:flutter_tools/src/build_system/targets/native_assets.dart';
import 'package:flutter_tools/src/cache.dart';
import 'package:flutter_tools/src/context_runner.dart';
import 'package:flutter_tools/src/features.dart';
import 'package:flutter_tools/src/globals.dart' as g;
import 'package:unified_analytics/unified_analytics.dart';

// The assemble CLI does not expose InstallCodeAssets as a standalone root.
// Run only its three hook actions, not the app's KernelSnapshot dependency.
Future<void> main(List<String> args) async {
  Cache.flutterRoot = io.Platform.environment['FLUTTER_ROOT']!;
  await runInContext(() async {
    final app = g.fs.currentDirectory;
    final output = g.fs.directory(args.single)..createSync(recursive: true);
    final env = Environment(
      projectDir: app,
      packageConfigPath: app.childFile('.dart_tool/package_config.json').path,
      outputDir: output,
      buildDir: app.childDirectory('.dart_tool/prebuilt-hooks'),
      cacheDir: g.cache.getRoot(),
      flutterRootDir: g.fs.directory(Cache.flutterRoot),
      fileSystem: g.fs, logger: g.logger, artifacts: g.artifacts!,
      processManager: g.processManager, platform: g.platform,
      analytics: const NoOpAnalytics(), generateDartPluginRegistry: false,
      defines: const {'TargetPlatform': 'android', 'AndroidArchs': 'android-arm64',
        'BuildMode': 'release', 'MinSdkVersion': '29', 'Flavor': 'arm64'},
    );
    if (featureFlags.isRecordUseEnabled) throw StateError('No RK recorded-use input');
    await const BuildHooks().build(env);
    await const LinkHooks().build(env);
    if ((await LinkHooks.loadHookResult(env)).dataAssets.isNotEmpty) {
      throw StateError('Data hooks changed: regenerate full assets with hook data');
    }
    final native = output.childDirectory('native_assets');
    if (native.existsSync()) native.deleteSync(recursive: true);
    await const InstallCodeAssets().build(env);
    // Node DT_NEEDEDs the runtime's different libsqlite3.so. The hook binary
    // has no SONAME and Dart loads it by this manifest entry, not its basename.
    final manifest = jsonDecode(await env.buildDir.childFile('native_assets.json').readAsString());
    final sqlite = manifest['native-assets']['android_arm64']['package:sqlite3/src/ffi/libsqlite3.g.dart'];
    if (sqlite case ['absolute', 'libsqlite3.so']) {
      const filename = 'libflutter_sqlite3.so';
      final dir = native.childDirectory('jniLibs/lib/arm64-v8a');
      await dir.childFile('libsqlite3.so').rename(dir.childFile(filename).path);
      sqlite[1] = filename;
    } else {
      throw StateError('Unexpected sqlite3 hook output: $sqlite');
    }
    await output.childFile('NativeAssetsManifest.json').writeAsString(jsonEncode(manifest));
  });
}
