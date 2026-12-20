# 构建 DSH Geek

本仓库保存 Single APK 的装配代码、前端补丁、构建脚本和发布输入说明；APK、签名材料、SDK、缓存和生成物不纳入版本控制。

## 目录

| 路径 | 用途 |
| --- | --- |
| `single-apk/build.py` | 组装最终 `com.termux` 单 APK：合并 Flutter 产物、Termux 终端、DirectHost/ProvisionRuntime、原生桥、运行时载荷并签名。 |
| `single-apk/provision/` | 首次启动准备 Termux prefix、Node 与 `dsh-termux` 引擎，以及 Android 侧补丁。 |
| `single-apk/native-rpc/` | `@dsh-geek/native-rpc` 宿主桥、`geek-native` profile 与 abwrap 沙箱。 |
| `single-apk/artifacts/dsh.tgz` | 固定校验和的 `dsh-termux` 0.3.0-rc.4-termux.1 引擎载荷。 |
| `single-apk/seam.tar.gz` | 引擎启动前修复到本机路径的桥接/删除接缝。 |
| `export/geek.patch` | 相对固定社区前端基线的完整源码补丁。 |
| `export/make-export.sh` / `refresh-patch.py` | 导出或刷新前端源码树与补丁。 |
| `full-android-build/` | Flutter/Android 构建：stage、Gradle、AOT 校验、RK/手机端 AOT 编译脚本。 |
| `full-runtime/` | 无 PRoot 的 Bionic/Termux 运行时装配输入。 |

## 1. 准备前端源码树

`export/upstream-revision` 固定了前端基线提交。将 `UPSTREAM_SOURCE` 指向包含该提交的 Git 仓库，然后生成 `dsh-geek/`：

```sh
UPSTREAM_SOURCE=/path/to/frontend/repo bash export/make-export.sh
```

修改前端源码后，确认所有路径都在 `export/upstream-files` 白名单内，再刷新补丁：

```sh
python3 export/refresh-patch.py > /tmp/geek.patch && cmp /tmp/geek.patch export/geek.patch
```

### Cordis 原生渲染引擎

`app/assets/cordis/cordis-native.js` 由 `app/cordis_native/build.mjs` 打包，需要 esbuild/react/react-reconciler 与 DSH rc.4 的 `packages/` 源；arm64 引擎库 `libdsh_cordis_qjs.so` 由 `app/cordis_native/native/build-android.sh` 生成，放进 `full-runtime/build/jniLibs/arm64-v8a/`（Gradle 的 `jniLibs.srcDir` 会带上它）：

```sh
CORDIS_NATIVE_DEPS=<node_modules> CORDIS_NATIVE_RC4=<rc4>/packages node dsh-geek/app/cordis_native/build.mjs
QJS_SRC=<quickjs> bash dsh-geek/app/cordis_native/native/build-android.sh "$PWD/full-runtime/build/jniLibs/arm64-v8a/libdsh_cordis_qjs.so"
```

改 `app/cordis_native/` 下的 JS 运行时后重建 bundle，并用 `QJS_SRC=<quickjs> bash dsh-geek/app/cordis_native/native/build-host.sh` 重建主机引擎，然后运行 `node test/*.mjs`。

在 Android arm64 宿主 JVM 上验证构建出的引擎库（与 App 相同的 JNI 面与消息协议，覆盖审批、加载、渲染、交互、撤回和 `host.call`）：

```sh
bash dsh-geek/app/cordis_native/test/jni/run-jni-probe.sh [libdsh_cordis_qjs.so 所在目录]
```

## 2. 生成 Dart AOT

前端 Dart 以预编译 AOT 方式进入 APK。在内存充足的 Linux ARM64 主机上编译 kernel：

```sh
python3 full-android-build/rk-src.py
# 将 full-android-build/downloads/rk-full-src.tar.gz 和 rk-compile.sh 上传到构建机
tar -xzf rk-full-src.tar.gz
HEAP_MB=7168 bash rk-compile.sh kernel
```

将 `out/app.dill` 与 `out/app.dill.sha256` 传回 Termux/Android ARM64 环境（需要 `full-android-build/flutter` 中固定的 `gen_snapshot`），生成 `libapp.so`：

```sh
HEAP_MB=7168 bash rk-compile.sh phone-aot
python3 full-android-build/check-aot.py out/libapp.so
```

把校验通过的 `libapp.so` 放到 `full-android-build/rk-out/libapp.so`。

## 3. 构建 Flutter Android 包

需要已准备的 Flutter 3.50.1 / Dart 3.14.0、JDK、Android SDK/NDK、Gradle 9.3.1 及离线 Pub/Maven 缓存。构建入口为 `full-android-build/run`：

```sh
python3 full-android-build/stage.py
bash full-android-build/run prebuilt-apk
```

产物位于 `full-android-build/project/app/build/app/outputs/flutter-apk/app-arm64-release.apk`。

`prebuilt.gradle` 从 `dsh-geek/app/build/full-assets-0a6v3jd_/flutter_assets` 取 Flutter 资产（不是直接读 live `app/assets`）。改动或新增资产（例如 `assets/cordis/`）后，先在已 stage 的 `full-android-build/project/app` 里生成新的资产目录，替换该 `flutter_assets`（不要带 `NativeAssetsManifest.json`/`native_assets`，它们由 `hook-out` 提供），再跑 `prebuilt-apk`：

```sh
# cwd=full-android-build/project/app, 与 full-android-build/run 相同的 Flutter/Android 环境
flutter build bundle --release --target-platform android-arm64 --dart-define=DSH_GEEK_BUILD=1 --asset-dir=<临时目录>
```

## 4. 组装并签名单 APK

需要 Android 构建工具（`javac`、`d8`、`aapt2`、`apksigner`、`zipalign`、`llvm-strip`）、官方 Termux donor APK、`BASELINE` 构建树及本地签名文件。`single-apk/build.py` 会核对所有输入哈希并在输出前验证包名、版本、ABI 和签名：

```sh
python3 single-apk/build.py
```

输出位于 `single-apk/build/`。版本、哈希和输出文件名在 `single-apk/build.py` 中固定；改动输入后必须同步更新校验值，不能绕过校验。

## 发布文件

每个 Release 包含：

- `dsh-geek-<版本>-arm64.apk`
- `SHA256SUMS`
- `update.json`（schema 1，指向本仓库 Release 的 APK、大小和 SHA-256）
