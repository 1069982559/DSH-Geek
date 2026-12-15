<p align="center">
  <b>简体中文</b> · <a href="README.en.md">English</a>
</p>

# DSH-Geek

`release/v18-single-apk` 跟踪 **Single v65**（最新构建：**v65**），一个实验性的 ARM64 Android 社区构建。**DSH 官方**（[`deepseek-ai/deepseek-harness`](https://github.com/deepseek-ai/deepseek-harness)，以官方 `@deepseek-ai/dsh` 0.3.0-rc.2 作为引擎/协议/插件基线）是上游参考。前端以固定版本的 DSH Go 1.7.0 社区分支（`ccch1mneyyy/dsh-Go`）为起点并针对 Geek 适配；DSH Go 是基于 DSH 的旁支，不是上游。后端为 `dsh-termux` 0.3.0-rc.2-termux.2，原生运行在 Termux 内：没有 PRoot、虚拟机或 Linux 虚拟层。它刻意使用 `com.termux` 包名，以便替代官方 Termux 并使用官方 Termux 软件源；它不是官方 Termux、DSH 官方或 DSH Go 发布版，也不能与官方 Termux 应用共存。

**上游术语：** 兼容性、协议与功能决策遵循 DSH 官方。`export/upstream-revision` 固定的是用于生成补丁的前端基线提交（DSH Go 社区分支），并不表示 DSH Go 是上游。

[完整前端适配清单](single-apk/frontend-matrix.md) · [DSH 核心适配表（以官方 DSH 为上游）](single-apk/dsh-core-matrix.md) · [单 APK 构建说明](single-apk/README.md) · [v65 abwrap 沙箱与官方媒体收口](single-apk/tests/v56-native-rpc-spike.txt) · [v53 官方 Harness 品牌与 DSH Geek 仓库](single-apk/tests/v53-official-harness-brand.txt) · [v47 构建与验证记录](single-apk/tests/v47-offline-core.txt)

![DSH-Geek Single v65: verified UI paths, backend-only coverage, closed-by-design items, unconnected features, and pending tests](single-apk/frontend-status.svg)

本仓库包含集成源码与测试，不包含 APK、签名材料，也不包含 DSH 官方或固定 DSH Go 源码检出的副本。`export/root-files` 列出所有受版本控制的路径。`export/upstream-files` 列出单个 Git 补丁覆盖的固定源码路径（DSH Go 前端分支，包括新增 Dart、Kotlin、XML、前端工具和离线 UI 测试）。

## 重建源码树

```sh
gh repo clone 1069982559/DSH-Geek
cd DSH-Geek
bash export/make-export.sh
git -C dsh-go status --short
```

该脚本需要 Bash 和 Git。它只抓取 `ccch1mneyyy/dsh-Go` 固定的 DSH Go 社区分支提交，校验其 ID，然后向新的分离检出及其索引应用补丁。最后一条命令显示暂存改动是预期结果。它拒绝使用已存在的 `dsh-go` 目录。离线环境可将 `UPSTREAM_SOURCE` 设为包含 `export/upstream-revision` 提交的本地 Git 仓库绝对路径。固定检出中的许可证与第三方声明保留在该检出中。

## 未包含的输入

| 组件 | 源码入口 | 外部输入与限制 |
| --- | --- | --- |
| G1 原生工作区 | `bash g1/build-export.sh` | ARM64 Termux、原生 Node/Bash 与模块、Android API 34 JAR（`ANDROID_JAR`）、JDK、Clang、patchelf 与 Android 打包工具。这是工程 APK，不是下述固定签名 APK 的可复现替代品。 |
| Bionic 运行时载荷 | `python3 full-runtime/stage.py` | 位于 `g1/build/DSH-Geek-G1-com.dshtermux.apk` 的精确签名基础 APK、其固定原生资产、上游 bridge 以及已安装的 `$PREFIX/lib/dsh-termux` 版本 `0.2.2-rc.5-termux.1`。脚本会校验输入；不要对本地重建的 APK 绕过哈希校验。 |
| 轻量 Flutter 宿主 | `python3 flutter-host/deps.py --fetch`，然后 `python3 flutter-host/build-export.py --assets PATH --libapp PATH` | 同一固定 G1 APK 与匹配签名者、已校验的宿主依赖、兼容的 ARM64 产品 AOT 库和 Flutter 资产。`sample.py` 需要已经准备的工具链和 Pub 缓存。这不是完整前端。 |
| 完整 Android 前端 | 带显式阶段的 `bash full-android-build/run` | 需要 JDK、Gradle 9.3.1、匹配的 Android SDK/build-tools、NDK/CMake、Flutter 3.50.1/Dart 3.14.0 以及已解析的 Pub/Maven 依赖。`gradle`、`sdk`、`ndk`、`stage`、`packages` 和装配阶段见 `full-android-build/build.sh`。预构建装配还要求匹配的已生成前端资产、包解析结果、原生资产和 `full-android-build/rk-out/libapp.so`。不提供 worker 或传输配置。 |

`toolchain/README.md` 说明 ARM64 Flutter 分发与 CLI 引导。其中提到的缓存文件和日志描述的是已准备好的机器，而不是全新克隆。完整前端辅助脚本位于导出后的 `dsh-go/app/tool/`。部分路径假定使用 Termux 并已有 SDK/缓存；源码导出本身并不是一键或逐位一致的 APK 构建。

本地工程签名请私下准备 `g1/build/local-probe.keystore.pass`（单行，仅所有者可读）。导出构建器读取该文件，绝不使用提交到仓库的密码。别名是 `probe`；需要已有签名时，请另行准备对应 keystore。G1 可为独立测试生成新的本地签名者，但它不会与固定 APK 匹配。签名者和密码都不应纳入版本控制。

## 历史 v17 引擎夹具

选定的原生 Android 布局是两个应用：`com.termux` 拥有 DSH 后端、HOME、PREFIX 和软件包；`com.dshtermux` 承载 dsh-Go 前端。其终端应请求独立 PTY，而不是附加到 Termux UI 会话。此布局不包含 PRoot、容器或第二套包树。在 v15 Geek 构建中，Settings > Hosts > Workspace > Termux terminal 仅在点击后请求 `RUN_COMMAND`。临时 IPv4 回环监听器和 Termux helper 会在启动 Bash 前各自校验独立的一次性凭据。关闭工作区会断开连接。这是行模式终端，不是全屏模拟器。v16 在该工作区增加主聊天引擎选择器。确认并完整重启应用后，Flutter 本地宿主使用自有的一只 stock Termux `dsh --profile web` 实例。该选择需主动开启，因为 Flutter 会把已保存的 provider 凭据同步到本地宿主。默认仍是 Bionic；旧工作区 Chat 标签不会迁移。v17 中，原生 Files 标签以只读方式列出所选 Termux 宿主的默认工作区（名称、子目录和刷新；不编辑内容）。它不跟踪单个会话选择的另一工作区。不复制会话历史。原生 Termux HOME/PREFIX 保持不变；该 DSH 实例将数据和默认工作区保存在 `$HOME/.local/share/dsh-go`。stock profile 支持核心聊天，不支持所有可选的 Geek bridge 端点。启动失败不会回退到 Bionic。

v17 仅在本应用启动的引擎中，为固定的 Termux 附件存储适配聊天文件暂存。暂存返回附件回执，而不是工作区中的文件。未知模块摘要保持官方 DSH 行为。独立测试 `local-api-test/termux-upload-wire.py` 和 `local-api-test/native-approval.cjs` 在一次性 HOME 中使用合成附件字节和显式写入决策，不需要付费模型或用户凭据。

官方 Termux 必须在 `~/.termux/termux.properties` 中设置 `allow-external-apps = true`（用 `termux-reload-settings` 应用），且用户必须授予 DSH-Geek 应用 Android Termux 命令权限。这是对 Termux 的广泛访问权限，而非仅终端权限。不需要 root。helper 需要已安装的 Termux `node` 和 `dsh-termux/node_modules/node-pty`。在 Termux 中运行 `python local-api-test/termux-pty-wire.py <release.apk>` 可检查打包的 helper。它不测试 Android 权限或 IPC 策略。

`node local-api-test/shared-termux-pty.cjs` 仅使用官方 Termux 中已安装的 DSH `node-pty` 检查后端原语。两个新 shell 共享测试文件和相同工具，但具有不同 TTY、目录和 shell 状态；关闭其中一个后另一个仍可响应。它不启动 DSH 服务、不附加到已有会话，也不验证 Android 冷启动与配对。

签名、夹具内容、预检与可选后端检查见[独立测试器](local-api-test/README.md)。这些检查不是端到端 Flutter 前端测试。

## 可选的 ARM64 编译器

G98 编译器脚本操作本地目录，而不是已配置的 worker。当 `dsh-go/app/build/full-src` 下有匹配的离线 Pub 解析、已生成的插件注册表和本地化、固定 Flutter/引擎 SDK、已填充的包缓存，以及现有的 `full-android-build/downloads` 目录时，`python3 full-android-build/rk-src.py` 会准备本地编译器输入归档。其中包含依赖 Dart 源码和产品平台二进制：不要提交、发布它，也不要仅因脚本受版本控制就认为其内容已经审查。

在全新的私有构建目录中检查本地生成的 bundle，将其解包到 `src/`，并在内存充足的 glibc Linux ARM64 上运行 `bash /path/to/rk-compile.sh kernel`（Dart 堆 6 到 8 GiB）。脚本会检查入口、SDK 和产品平台。其 `out/app.dill` 与校验和是 glibc x86-64 上的 `x64-aot`，或兼容 Android ARM64 上配合固定 `PHONE_GEN_SNAPSHOT` 的 `phone-aot` 的输入。可选的 `rk-snapshot-host.sh` 要求工作目录中有 `rk-compile.sh`，并使用带有已认证 APT 元数据的兼容 Debian 主机；它会提取当前候选软件包，而不是固定发行版快照。可能需要公开下载。只有用 `full-android-build/check-aot.py` 校验生成的 `out/libapp.so` 后，才应将其作为 `full-android-build/rk-out/libapp.so` 提供给对应构建。不包含 SDK、归档、内核、AOT 输出、worker 访问或传输配置。

## 维护基线

刷新前先协调一个稳定快照。根目录默认忽略新文件，包括嵌套检出、SDK、缓存、软件包、签名材料、日志、主目录、设备记录和私有 worker 配置。绝不使用递归强制添加。对于新的源文件，先审查，并将其精确路径加入相应清单。

```sh
candidate=$(mktemp)
python3 export/refresh-patch.py > "$candidate"
cmp "$candidate" export/geek.patch
```

存在差异只表示候选变更，不代表批准发布。导出器使用临时索引和对象目录，包含新文件，并将旧 Gradle 签名凭据字面量改为密码文件查找。它拒绝意外路径。替换受版本控制的补丁前，先在本地审查并扫描候选内容，再在另一个全新检出中测试 `make-export.sh`。只暂存指定路径，将索引与清单比较，并在提交前扫描整个暂存 diff 及其 blob。对本地原始 G1/Flutter 签名脚本的修改，应移植到对应的 `build-export` 脚本；不要暂存原始脚本。
