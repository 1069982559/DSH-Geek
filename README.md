<p align="center">
  <b>简体中文</b> · <a href="README.en.md">English</a>
</p>

# DSH Geek

DSH Geek 是为 Android 构建的 **DSH（DeepSeek Harness）应用**。它不只是安卓上的 Agent 客户端，也可以直接当作 **Termux** 使用：内置终端、Bash、Node 和完整 Termux 软件源环境。

当前公开主线版本：**0.1.2**（ARM64 · Android 10+）。

[下载最新版](https://github.com/1069982559/DSH-Geek/releases/latest) · [适配情况](ADAPTATION.md) · [从源码构建](BUILDING.md)

## ⚠️ 安装前注意：包名与 Termux 相同

DSH Geek 的应用包名是 **`com.termux`**，与官方 Termux **完全相同**。

- **不能与官方 Termux 共存**：同一包名无法同时安装。已安装官方 Termux 时，请先备份重要文件、仓库和会话，再卸载官方 Termux。
- **会接管 Termux 的私有目录**：DSH Geek 使用 `/data/data/com.termux`，其中 `$PREFIX=/data/data/com.termux/files/usr`、`$HOME=/data/data/com.termux/files/home`，并自带 Termux bootstrap、终端模拟器和 Termux 官方软件源。
- **独立签名**：DSH Geek 是社区构建，不是官方 Termux、DeepSeek Harness 或 DeepSeek 发布版；它不会收到官方 Termux 的 APK 更新。
- 如果此前装过签名不同的旧版，也需要先卸载旧版；卸载会清除应用数据，请先备份。

### 为什么使用 `com.termux` 包名？

Android 通过包名隔离应用数据和权限。Termux 的 bootstrap、`$PREFIX` 路径、APT 软件源、预编译二进制以及大量脚本都预设了 `com.termux` 这个身份和 `/data/data/com.termux/files/...` 路径。

如果改用其他包名，要么只能维护一份单独的 Linux 环境并依赖 PRoot/虚拟机，要么大量 Termux 包、二进制和脚本无法直接复用。DSH Geek 希望用 **Android 原生 Bionic + Node** 直接运行 DSH，不引入 PRoot、虚拟机或第二套 rootfs；复用 `com.termux` 让我们可以直接接管并复用整套 Termux prefix、终端和软件源，也让你熟悉的 `pkg`/`apt`、`$PREFIX/bin/bash`、`~/storage` 等用法继续有效。

代价是 DSH Geek 必须独占这个包名。因此我们把“不能与官方 Termux 共存、安装前先备份并卸载官方 Termux”放在 README 最前面。

## 它是什么

### 一个完整的 DSH 应用

- 后端是官方 DSH 引擎的 Termux/Android 分发 **`dsh-termux`**（基于 `@deepseek-ai/dsh` 0.3.0-rc.2）。
- 原生 Flutter 界面，覆盖对话、会话、工作区、文件、终端、模型渠道、技能、子代理、自动化、插件和设置。
- 支持工具权限审批、工作区写沙箱、手机存储映射、官方 DSH Web 网页界面和 Termux OpenSSH 远程主机。
- 直接运行在 Termux 私有 prefix 内，**没有 PRoot、虚拟机或 Linux 虚拟层**。

### 也可以当作 Termux 使用

- 真实 Termux 终端模拟器、PTY 和 Bash。
- 标准 Termux `$PREFIX` / `$HOME` 目录和 `pkg`/`apt` 软件源。
- 首次启动自动准备 Termux bootstrap、Node 24 及常用工具：Git、Python、ripgrep、jq、tmux、OpenSSH、curl、unzip 等。
- 授权后可通过 `~/storage/shared`、`~/storage/downloads` 等路径访问手机共享存储。
- 可以在终端里运行 Node、npm/pnpm、Shell 脚本，并直接使用 DSH CLI/引擎；终端会话也会以“Termux 终端”分区出现在应用内。

## DSH 总体架构

DSH 是一个分层的 Agent 平台：客户端通过 HTTP + WebSocket 连接引擎；引擎基于 Cordis 插件内核，负责会话、工作区、工具、模型路由、审批和官方 Web 界面；工具与终端在宿主运行时中执行。DSH Geek 直接使用 Termux 私有 prefix 和 Bionic Node 运行 `dsh-termux`，不引入 PRoot、虚拟机或兼容层。

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/architecture-zh-dark.svg">
    <img src="docs/architecture-zh-light.svg" alt="DSH Geek 架构图：Android 应用内的 Flutter UI 与 Kotlin 宿主，通过回环协议和 NativeRPC 连接 Termux prefix 内的 DSH 引擎" width="100%">
  </picture>
</p>

- **引擎层**：官方 `@deepseek-ai/dsh` 负责任务循环、会话持久化（JSONL）、工作区、模型路由、工具系统、审批和插件生命周期，基于 Cordis 服务与插件装配。
- **协议层**：Flutter 使用纯 Dart 的 `dsh_client` 通过本机回环 HTTP/WebSocket 连接引擎；同一套协议也可连接 SSH 远程主机。官方 Web UI 由引擎自带的 `host-webserver` / `web-app` 提供。
- **插件层**：模型渠道、工具、媒体、界面扩展、技能和子代理以 Cordis 插件/Bundle 形式挂载；DSH Geek 只增加宿主集成适配（`@dsh-geek/native-rpc` 与 abwrap 沙箱）。
- **单 APK 宿主**：Flutter 负责交互，Kotlin 负责 Android 生命周期、Termux prefix 准备、PTY、存储映射和安装。DSH 引擎以应用自身 UID 在 Termux prefix 中直接运行 Node；工具和 Bash 默认受工作区边界约束，越权操作走审批；授权后共享存储通过 `~/storage` 符号链接暴露给终端和引擎。

## 性能与资源占用

下表保留 DSH Geek 0.1.1（`dsh-termux 0.3.0-rc.2-termux.3`，Node 24.24.0）与 DSH Go 2.0.0（Node 24.22.3）在 test1（Android 15 arm64）同脚本下的历史实测：

| 指标 | DSH Go 2.0.0 | DSH Geek 0.1.1 |
|---|---:|---:|
| 引擎运行后常驻进程 | 4 个（App、提醒、引擎 Node、phone relay） | **2 个（App、引擎 Node）** |
| 前台运行 120 秒空闲 CPU | 2.01% 单核（1.91–2.11%） | **1.19% 单核（1.18–1.21%）** |
| 前台运行 120 秒总 PSS | 508.5 MiB（506.1–510.9） | 510.6 MiB（505.4–515.7） |
| 按 HOME 后台静置 120 秒总 PSS | 453.8 MiB | **417.0 MiB（-8.1%）** |
| 按 HOME 后台 60 秒 CPU（单样本） | 0.65% 单核 | 1.07% 单核 |
| 冷启到端口就绪（launch 起算） | 14.1–14.6 s | 16.5–17.6 s |
| 安装 APK | 274.5 MiB（287,809,158 B） | **267.9 MiB（280,853,839 B，-2.4%）** |
| 独立 Node 启动中位数 | 93 ms | 276 ms |

DSH Geek 在 DSH Go 基础上继续优化后台负载与内存占用：**常驻进程减半、前台空闲 CPU 低约 40%、后台内存低约 8%、线程和 FD 更少、APK 更小**。前台运行总 PSS 与 Go 基本持平；Go 的优势在独立 Node 启动和冷启端口就绪更快（Geek 的 Node 交叉编译被上游禁用快照与内置代码缓存）。详细原始记录见 `archive/receipts/v73-geek-vs-go.txt`。

DSH Geek 0.1.2 升级到 `dsh-termux 0.3.0-rc.2-termux.7`，修复 watcher 轮询并裁剪载荷与 AOT 调试符号：同 test1、同脚本实测待机 CPU **2 ticks / 61.812 s = 0.032% 单核**、前台总 PSS **499.4 MiB**、常驻 **2 个进程**、APK **200.7 MiB（210,476,367 B，较 0.1.1 发布包 -47.7%）**，冷启到端口就绪约 **16.5–17.2 s**。记录见 `archive/receipts/v85-optional-experimental-prune.txt`、`v86-aot-strip.txt`。

## 下载与安装

- 当前版本：**0.1.2**
- 平台：**Android 10+（API 29+）**，**arm64-v8a**
- Release 文件：`dsh-geek-0.1.2-arm64.apk`、`SHA256SUMS`、`update.json`
- 首次启动需要联网完成 Termux 软件源和运行时的首次准备。
- 再次强调：**安装前请先卸载官方 Termux 并备份其数据**；DSH Geek 与官方 Termux 不能共存。

适配范围、已收口功能、未打通项和验收状态见独立的 [ADAPTATION.md](ADAPTATION.md)。

## 参考项目与致谢

- **DSH 官方**：[`deepseek-ai/deepseek-harness`](https://github.com/deepseek-ai/deepseek-harness) — 官方 DSH 引擎、协议与插件基线（`@deepseek-ai/dsh` 0.3.0-rc.2）。
- **dsh-termux**：[`1069982559/dsh-termux`](https://github.com/1069982559/dsh-termux) — 为 Termux/Android 构建的 DSH 引擎分发。
- **Termux**：[`termux/termux-app`](https://github.com/termux/termux-app) — 终端模拟器、bootstrap 与软件源生态。
- **DSH Go**：[`ccch1mneyyy/dsh-Go`](https://github.com/ccch1mneyyy/dsh-Go) — 最初的社区 Android DSH 前端与工程基础，DSH Geek 的前端和早期实现建立在其工作之上。

最后，特别感谢 **DSH Go** 项目及其贡献者。没有 DSH Go 打下的基础，就没有今天的 DSH Geek。

DSH Geek 是社区项目，与 DeepSeek、Termux 官方及 DSH Go 上游均无隶属关系。
