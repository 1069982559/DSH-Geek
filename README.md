<p align="center">
  <b>简体中文</b> · <a href="README.en.md">English</a>
</p>

# DSH Geek

DSH Geek 是为 Android 构建的 **DSH（DeepSeek Harness）应用**。它不只是安卓上的 Agent 客户端，也可以直接当作 **Termux** 使用：内置终端、Bash、Node 和完整 Termux 软件源环境。

当前公开主线版本：**0.1.8**（ARM64 · Android 10+）。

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

- 后端是官方 DSH 引擎的 Termux/Android 分发 **`dsh-termux`**（基于 `@deepseek-ai/dsh` 0.3.0-rc.4）。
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

以下对比均在 test1（Android 15 arm64）使用同一套 `/data/local/tmp/bench` 脚本。DSH Go 2.0.0 与 DSH Geek 0.1.1 为历史实测（v73/v76）；DSH Geek 0.1.2 为 2026-12-18 复测（v88，`dsh-termux 0.3.0-rc.2-termux.7`，Node 24.24.0；Go 为 Node 24.22.3）：

| 指标 | DSH Go 2.0.0（历史） | DSH Geek 0.1.1（历史） | DSH Geek 0.1.2（当前） |
|---|---:|---:|---:|
| 引擎运行后常驻进程 | 4 个（App、提醒、引擎 Node、phone relay） | 2 个（App、引擎 Node） | **2 个（App、引擎 Node）** |
| 前台空闲 CPU（run-long 60 s 窗口） | 2.01% 单核（1.91–2.11%） | 1.19% 单核（1.18–1.21%） | **0.032% 单核（2 ticks/61.9 s）** |
| 前台总 PSS（run-long 结束） | 508.5 MiB（506.1–510.9） | 510.6 MiB（505.4–515.7） | **499.0 MiB（510,986 kB）** |
| run-stack 45 秒总 PSS | 652.8 MiB（3 次均值，649.8–654.7） | 518.0 MiB（单次） | **500.1 MiB（512,060 kB）** |
| 按 HOME 后台静置 120 秒总 PSS | 453.8 MiB（464,682 kB） | 417.0 MiB（427,006 kB） | **417.1 MiB（427,159 kB）** |
| 按 HOME 后台 60 秒 CPU | 0.65% 单核（39 ticks/60 s） | 1.07% 单核（64 ticks/60 s） | **0.033% 单核（2 ticks/60 s）** |
| 冷启到端口就绪（run-long） | 14.12 s（14.0–14.3，2 次均值） | 17.59 s（16.8–18.4，2 次均值） | **16.95 s（单次）** |
| run-stack 冷启到就绪 | 14.22 s（3 次均值：13.96–14.55） | 16.52 s（单次） | **16.22 s（单次）** |
| run-stack 点击→就绪 | 8.75 s（3 次均值：8.47–9.10） | 11.21 s（单次） | **10.83 s（单次）** |
| 安装 APK | 274.5 MiB（287,809,158 B） | 267.9 MiB（280,853,839 B，v73 实测） | **200.7 MiB（210,476,367 B）** |
| 独立 Node 启动中位数 | 93 ms（10 次） | 276 ms（10 次） | **258 ms（15 次）** |

DSH Geek 0.1.8 接入官方 Cordis 标准插件的原生渲染：在设置→能力→大肥鱼可直接打开 React 设置页并操作停用/启用；QuickJS 运行在 Android `isolatedProcess`，worker 退出后自动恢复；补输入法合成、焦点/失焦、键盘类型与 `select`/`optgroup`；不支持的原生界面（如星汐 Canvas）会提示原因并回退官方 Web。当前原生覆盖 `settings.section`、`conversation.composer.dock`、`shell.overlay`、`conversation.hero.options` 四类插槽，图片、聊天内联卡片与模块样式资源待后续版本。

DSH Geek 0.1.7 接入官方 DSH 0.3.0-rc.4 引擎（`dsh-termux 0.3.0-rc.4-termux.1`），插槽目录对齐 rc.4（152 个官方键，含 `app-cast.overlay`），Cordis 动态插件按 `dyn/<pluginId>` 与 `<pluginId>.<packageId>` 匹配并遵守 active 占用；同步岛屿查找、配方与 ui.json schema。

DSH Geek 0.1.6 插件市场只显示使用标准 DSH 协议（未启用 DSH Go 原生适配）的插件；读取 `dsh-go.json` 的 `dshGo.adapted` 标记过滤，不展示 DSH Go 适配分区、风险、截图等 sidecar 信息。

DSH Geek 0.1.4 修复本地原生 RPC 下嵌套投影映射解码导致上下文占用环不显示；输入框下方权限在工作区内修改时简写为「工作区」并避免溢出。

DSH Geek 0.1.3 移除部分上游代码：移除伙伴小屋、轻量伙伴、酒馆及其入口、资源与依赖，保留语音通话与朗读；输入框下方改为左侧模型选择、居中会话权限、右侧上下文占用环。

DSH Geek 0.1.2 相对 DSH Go 2.0.0：常驻进程减半，前台空闲 CPU 低约 98.4%，run-long 总 PSS 低约 1.9%，run-stack 45 秒总 PSS 低约 23.4%，按 HOME 后台 PSS 低约 8.1%、后台 CPU 低约 95%，单 APK 小 26.9%。冷启到端口就绪仍慢约 2.8 秒（16.95 s vs 14.12 s），独立 Node 启动仍慢于 Go（258 ms vs 93 ms），但较 0.1.1 的 276 ms 改善。相对 0.1.1，0.1.2 的前台空闲 CPU 由 1.19% 降至 0.032%，APK 较表中 v73 实测包缩小 25.1%（较 0.1.1 正式发布包 402,812,309 B 缩小 47.7%）。原始记录见 `archive/receipts/v73-geek-vs-go.txt`、`v76-b10-device.txt`、`v88-perf-table-0.1.2.txt`。

### 历史 Node 运行时基准（v73；Geek 0.1.1 / Go 2.0.0）

0.1.2 的 Node 仍为 24.24.0，未重测以下四项底层基准：

| 指标 | DSH Go 2.0.0 | DSH Geek 0.1.1 |
|---|---:|---:|
| Node SHA-256 256 MiB wall | ~184–188 ms | ~184–188 ms |
| JS 循环 CPU | ~340–349 ms | ~341–391 ms |
| Node 256 MiB 写入 | 305.8 MB/s | 274.4 MB/s |
| Node 256 MiB 读取 | 623.1 MB/s | 621.8 MB/s |

## 下载与安装

- 当前版本：**0.1.8**
- 平台：**Android 10+（API 29+）**，**arm64-v8a**
- Release 文件：`dsh-geek-0.1.8-arm64.apk`、`SHA256SUMS`、`update.json`
- 首次启动需要联网完成 Termux 软件源和运行时的首次准备。
- 再次强调：**安装前请先卸载官方 Termux 并备份其数据**；DSH Geek 与官方 Termux 不能共存。

适配范围、已收口功能、未打通项和验收状态见独立的 [ADAPTATION.md](ADAPTATION.md)。

## 参考项目与致谢

- **DSH 官方**：[`deepseek-ai/deepseek-harness`](https://github.com/deepseek-ai/deepseek-harness) — 官方 DSH 引擎、协议与插件基线（`@deepseek-ai/dsh` 0.3.0-rc.4）。
- **dsh-termux**：[`1069982559/dsh-termux`](https://github.com/1069982559/dsh-termux) — 为 Termux/Android 构建的 DSH 引擎分发。
- **Termux**：[`termux/termux-app`](https://github.com/termux/termux-app) — 终端模拟器、bootstrap 与软件源生态。
- **DSH Go**：[`ccch1mneyyy/dsh-Go`](https://github.com/ccch1mneyyy/dsh-Go) — 最初的社区 Android DSH 前端与工程基础，DSH Geek 的前端和早期实现建立在其工作之上。

最后，特别感谢 **DSH Go** 项目及其贡献者。没有 DSH Go 打下的基础，就没有今天的 DSH Geek。

DSH Geek 是社区项目，与 DeepSeek、Termux 官方及 DSH Go 上游均无隶属关系。
