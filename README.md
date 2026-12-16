<p align="center">
  <b>简体中文</b> · <a href="README.en.md">English</a>
</p>

# DSH Geek

DSH Geek 是为 Android 构建的 **DSH（DeepSeek Harness）应用**。它不只是安卓上的 Agent 客户端，也可以直接当作 **Termux** 使用：内置终端、Bash、Node 和完整 Termux 软件源环境。

当前公开主线版本：**0.1.0**（ARM64 · Android 10+）。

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

DSH 本身是一个分层的 Agent 平台：

```text
客户端（原生 Flutter / 官方 DSH Web）
        │  HTTP + WebSocket（DshClient / 官方 Web 协议）
        ▼
DSH 引擎（Node.js / TypeScript）
  ├─ 会话、工作区、文件、终端、任务与自动化
  ├─ 模型与 Provider 路由、账号/API Key
  ├─ 工具调用、权限审批、沙箱边界
  ├─ Cordis 插件内核与 Bundle/插件管理
  └─ 官方 host-webserver + web-app
        │  工具/子进程/PTY
        ▼
宿主运行时（Termux prefix + 文件系统 + 外部存储）
```

- **引擎层**：官方 `@deepseek-ai/dsh` 负责任务循环、会话持久化（JSONL）、工作区、模型路由、工具系统、审批和插件生命周期；基于 Cordis 提供服务与插件装配。
- **协议层**：Flutter 使用纯 Dart 的 `dsh_client` 通过本机回环 HTTP/WebSocket 连接引擎；同一套协议也可连接远程主机。官方 Web UI 由引擎自带的 `host-webserver` / `web-app` 提供。
- **插件层**：模型渠道、工具、媒体能力、界面扩展、技能和子代理等以 Cordis 插件/Bundle 形式挂载；DSH Geek 只增加与宿主集成相关的适配插件。

DSH Geek 的单 APK 结构：

```text
┌──────────────────── Android 应用（com.termux · arm64）────────────────────┐
│ Flutter UI（Dart / Riverpod）          │ Kotlin 原生宿主                  │
│  聊天 / 会话 / 文件 / 设置 / WebView    │  DirectHost、ProvisionRuntime、    │
│                                        │  Termux PTY/JNI、存储、安装器      │
└───────────────┬────────────────────────┴───────────────┬──────────────────┘
                │ 本机回环 HTTP/WebSocket                │ NativeRPC / PTY
                ▼                                        ▼
┌──────────────── Termux 私有 prefix 与 HOME（com.termux）──────────────────┐
│ Bash / Node 24 / pkg / git / Python / rg / jq / tmux / …                  │
│ DSH 引擎（dsh-termux，geek-native profile）                                │
│   ├─ 官方 DSH 核心服务与 Cordis 插件                                       │
│   ├─ @dsh-geek/native-rpc（宿主桥接）                                      │
│   ├─ abwrap workspace-write 沙箱                                          │
│   └─ 官方 DSH Web（127.0.0.1:43177）                                       │
└───────────────────────────────────────────────────────────────────────────┘
```

Flutter 负责交互界面，Kotlin 负责 Android 生命周期、Termux prefix 准备、PTY、存储映射和安装；DSH 引擎以应用自身 UID 在 Termux prefix 中直接运行 Node，不经过 PRoot。工具和 Bash 默认在工作区边界内执行，越权操作走审批；手机共享存储在获得系统授权后通过 `~/storage` 符号链接暴露给终端和引擎。

## 下载与安装

- 当前版本：**0.1.0**
- 平台：**Android 10+（API 29+）**，**arm64-v8a**
- Release 文件：`dsh-geek-0.1.0-arm64.apk`、`SHA256SUMS`、`update.json`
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
