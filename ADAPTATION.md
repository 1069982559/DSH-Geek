# DSH Geek 适配情况

本文件记录公开主线 **0.1.0** 对官方 DSH 功能及 Geek 附加功能的当前适配状态，作为独立适配清单维护，不写入主 README。

- 上游基线：官方 `@deepseek-ai/dsh` 0.3.0-rc.2（DeepSeek Harness）
- Android 后端：`dsh-termux` 0.3.0-rc.2-termux.2
- 状态按功能组统计，不代表代码覆盖率。

## 状态标记

| 标记 | 含义 |
| --- | --- |
| ✓ | 已打通，并在 Android 单 APK 线上有实际验收记录。 |
| △ | 仅后端/协议/离线夹具通过，尚未完成完整 Flutter 页面链路验收。 |
| ◐ | 部分通过，部分子项仍待完成。 |
| ⊗ | DSH Geek 主动收口/替换/移除，不计入待修缺口。 |
| ✗ | 未主动收口，但当前明确不可用或缺少必要本机后端。 |
| ? | 待验收，证据不足。 |

## 统计

- **官方 DSH 核心**：32 组 — ✓ 27、◐ 3、⊗ 2、? 0、✗ 0；未完全打通 3 组。
- **前端与附加功能**：56 组 — ✓ 26、△ 3、◐ 6、✗ 3、? 8、⊗ 8、`⊗ / ?` 2；不计纯 ⊗ 收口项，未完全通过 22 组（若将 2 个 `⊗ / ?` 也视为已收口，则为 20 组）。
- **运行时**：直接使用 Termux 私有 prefix + Android/Bionic Node，不使用 PRoot 或虚拟机。
- **Web/远程**：官方 DSH Web 已通过应用内 WebView 和 Termux OpenSSH 远程主机提供。

## 官方 DSH 核心功能

### 会话与回复
| 功能 | 状态 | 现状 |
| --- | --- | --- |
| 新建、发送、真实 DeepSeek 回复 | ✓ | v20 全新客体返回精确 `88888`，1.5 s、1 step。 |
| 会话列表、重开、改名、归档、搜索、恢复、分叉、置顶 | ✓ | v20 Flutter 全部实际走过；归档项可在搜索中恢复并重开。v39 让 Termux 会话以普通 Host Session 的身份进入同一左侧队列；v40 改为 `Termux 终端`/`AI 会话` 两个可收缩分区。v41 让 AI 活动列表只保留归档，永久删除只在归档页出现；Termux 长按删除会话或 exit 会停命令、关 PTY 并移除行。v42 给本机 dsh-termux 装上删除接缝，Termux 删除会真正删除并 tombstone Host 记录，归档页永久删除也启用；v43 让 Termux 行支持置顶/文件夹/多选，并区分归档限制。 |
| 停止当前回合 | ✓ | v20 生成中点击 Stop，UI 和重开会话均为 Interrupted。 |
| 流式分片渲染、WebSocket 断线自动续接 | ✓ | v47 P1：会话记录 6 个 stream chunk；流式中途 REJECT 引擎端口 3 s，同一回合 5.3 s 内完整结束。 |
| 文件附件、图片附件到发送和模型读回 | ✓ | v20 系统文件选择器选择文本和 PNG；模型精确读回文本并正确描述图片。 |
| Markdown、代码块、表格、工具卡、轨迹/上下文渲染 | ✓ | v48：标题、粗斜体、行内代码、链接、列表、引用、dart 代码、表格和公式全部渲染；工具卡展开为 Read mention-test.txt；turn trajectory 显示 Model/Tools/Thinking/Read/usage。 |
| `/` 命令、`@` 引用、快捷提示 | ✓ | v48：`/` 面板显示 New chat/Model/Compact/Permission/Plan/Goal，`/new` 执行；会话内 `@` 列出 docs/、mention-test.txt 和会话，选择文件生成引用 chip，发送气泡显示 File: mention-test.txt。 |
### 工作区与文件
| 功能 | 状态 | 现状 |
| --- | --- | --- |
| 添加工作区、切换、改名、置顶、在工作区内新建会话 | ✓ | v20 添加 `core-proj`、切换、改名 `core-acceptance`、置顶，并在其中新建会话。 |
| 工作区分组、移除登记 | ✓ | v48：添加 ~/workspace、Manage workspaces、建组 P2Group 并归组；Remove workspace 确认「Folder and chats stay」，列表清空而目录和会话保留。 |
| 文件列表、正文预览 | ✓ | v20 All features > Files 列出工作区文件并预览正文。 |
| 建目录、编辑、下载、PDF/媒体预览 | ✓ | v35 修复下载；v43 增加文本编辑/建目录和 Termux 私有路径回退。v48：preview-test.png 打开图片预览（Save to Photos/Share/More），preview-test.pdf 渲染 Page 1/1，WAV 打开 0:02 播放器，MP4 打开 0:02 视频播放器与 Open in another app。 |
| 手机共享存储 `/sdcard` 暴露给引擎 | ✓ | v26 修复 `RuntimePlugin` 的 native bridge：把 `storageStatus`、`requestStorage`、`openAllFilesAccess` 从 GEEK 专用分支路由到原有正常分支。实测先撤销 READ/WRITE 与 All-files 授权，再点权限页“访问手机文件”会弹出系统授权框；允许后两项均 `granted=true`、开关保持开启、引擎重启。v22 起 DirectHost 会在授权后建立 `~/storage/{shared,downloads,documents,dcim,pictures,music,movies}`；v26 在 DSH Terminal 写 `/sdcard/Download/dsh-storage-26.txt`，宿主 root 读回 `STORAGE-BRIDGE-26`。v30 用同一补丁重新 provision 并保持 Running。SAF 仍只做导入导出。 |
### 工具、权限与运行时
| 功能 | 状态 | 现状 |
| --- | --- | --- |
| read/write/bash 工具 | ✓ | 工作区 write/read 正常；bash 在无沙箱后端时 fail-closed，经 danger-full-access 审批后执行。 |
| 权限预设与审批卡 | ✓ | v20 三档预设可见；Decline 记录 `rejected` 且目标不存在，Allow once 记录 `allowed-once` 且文件精确。 |
| workspace-write 沙箱 | ✓ | v65 将 `dukmu/abwrap-android` 3.0.4 作为官方 `dsh-sandbox-local` 的 `runnerCommand`；test1 真机验证工作区写入、工作区外写入被拒（read-only filesystem）以及子代理 bash 的工作区写入。 |
| 会话终端（持久 PTY） | ✓ | v22 在 Standard preset 挂载 `persistent-shell`（`pty` + `terminal-bash`），并给 `@deepseek-ai/dsh-subprocess-local` 增加 Android 视为 Linux 的进程检查补丁。v22 Flutter Terminal 页显示 bash 标签并实际执行工具链命令；v21 已先验证 `echo TERMINAL-OK-21`。v39 把 新对话 分流为 AI 对话 / Termux 会话，新会话从 Termux home 开始。v40 一个 Termux 会话只保留一个 PTY（无 tab/+），旧多 tab 在打开时收敛。v41 把 AI 活动列表的永久删除收进归档页，并把 Termux 改为长按「删除会话」或 `exit`：关闭全部 PTY、清标记、移除左栏行，不进入归档。v42 已给本机 Host 补上接缝，AI 归档页和 Termux 删除均可用。v43 增加文本编辑保存桥（精确版本 + 工作区边界）、Termux 私有路径的 PDF/媒体预览回退和 Termux 行置顶/文件夹。两处补丁均已写入 `provision/install.bash`。 |
| 本地引擎运行时 | ✓ | 直接使用 Termux Node 24；没有 PRoot rootfs，启动和依赖更轻。 |
| 工具链：node/curl/unzip | ✓ | app prefix 内可用。 |
| 工具链：git/python/tmux/ripgrep/jq | ✓ | v22 首次安装在 app prefix 内实测：Git 2.56.1、Python 3.14.10、ripgrep 16.0.0、jq 1.8.2、tmux 3.8a、Node 24.23.0；安装脚本在 publish 前检查 `git/python3/rg/jq/tmux` 存在。首次包阶段约 8 分钟、918 MB；缓存制品与引擎后 prefix 约 2.2 GB。 |
| 通过 apt 安装包并持久化 | ✓ | v30 在 `install.bash` 中直接修补 `@deepseek-ai/dsh-tool-bash`：对 `apt`/`apt-get`/`pkg`/`dpkg -i`/`apk add` 单独调用 `ctx.approval.request`，显示“允许安装系统软件包？”；批准后只让这一条命令以 danger-full-access 执行，会话保持 Workspace write。临时 Key 实测：模型发起 bash 越权请求，App 弹出包安装审批卡，Allow once 后 `pkg install -y cowsay` 执行成功，`dpkg -s cowsay` 为 `install ok installed`；v30 重装并重新 provision 后 cowsay 仍在。`never` 策略会跳过该审批。 |
### 模型、技能、子代理与自动化
| 功能 | 状态 | 现状 |
| --- | --- | --- |
| DeepSeek Key 输入、保存、引擎同步、清除 | ✓ | v20 完成输入/保存/同步/清除，结束时 App Not set、引擎 `refs: {}`。 |
| 模型切换、思考强度、默认模型、自定义渠道 | ✓ | v31 用保留的临时 Key 实测。Models → New chat defaults 设 `V4 Pro / Max`，新聊天命中并记录 `deepseek-official / deepseek-v4-pro / max`；会话内切到 `V4.1 Flash / Low`，下一轮记录 `deepseek-official / deepseek-flash / low`（1.9 s）。新增 OpenAI 兼容渠道 `DeepSeekCustom`（`https://api.deepseek.com/v1`）发现 2 个模型，测试连接 `Connected · Listed 2 models`，实际回合记录 `custom-deepseekcustom / deepseek-flash / low`（3.3 s）。引擎重启和重新 provision 后 Key、渠道与最后选择保留。按官方 DSH 默认模型语义仅保留 last-choice；Geek 前端已删除 DSH Geek 的固定默认 UI 与 `rememberLastSelection` 处理；删除渠道后旧最后选择会提示重新选择。 |
| 技能列表与调用 | ✓ | v32 在 `$DSH_HOME/skills/v32-test/SKILL.md` 写入测试技能；新会话的 Skills 页显示 `/v32-test`，点“Use in chat”把 `/v32-test ` 放进输入框，发送后模型精确回复 `V32-SKILL-OK`（1.4 s、1 step、10.2K tokens，会话 `session-6f66889b`）。已打开过的旧会话不会立刻看到新技能，需要新会话；且页面提示 `~/.dsh` 与实际 `$DSH_HOME/skills` 不一致。 |
| 子代理/团队谱系、任务和消息 | ◐ | 普通子代理通过：模型用 `subagent` 派出 2 个，Chat details 显示 `Subagents 2`，两个子会话分别 `Completed`，标签、父会话和结果可查。Agent Team 未通过：要求“2 teammates + shared task”后只生成两个 continuable 子会话（`Team marker reply A/B`，均回复 `TEAM-V32-OK`），Lead 的 `agentTeam` 仍是 `tasks: []`，Agent Team 页仍是 `Members 0 / Tasks 0`。v43 页面在实验 bundle 缺失时改为直接开启内置 `agentTeams/setEnabled` 并刷新投影；模型实际派出 teammate/任务仍需新会话验证。 |
| 自动化新建、定时、编辑、历史、授权 | ✓ | v32 用编辑器新建 `V32Automation`（`Reply with V32-AUTOMATION-OK`，Daily 09:00），详情显示 Active、Next Tomorrow 09:00；Run now 后 `schedule.json` 记录 delivery，链接会话第二轮返回 `V32-AUTOMATION-OK`；重新打开详情后 Run history 显示 Today 22:48；改名到 `V32AutomationEdited`、删除后 `tasks: {}`。创建由用户显式点击 Create 承担授权，未出现额外审批卡；模型创建的 RRULE 在编辑器显示为 Custom。 |
| 插件列表、安装、启停、更新、卸载 | ◐ | v33 预装 pnpm 10.26.2 后，Plugin market 安装社区 `Skin care` 0.3.1 到本机 web profile，Enable 开关和 Uninstall 通过。v34 检查唯一官方市场插件 `@ccch1mneyyy/dsh-media` 0.3.1：它要求 DSH 0.2.1-rc.4 || 0.2.2-rc.1，当前 0.2.2-rc.5，详情页明确显示不兼容，未强制安装；原生页面没有版本豁免入口。社区 `Made for DSH Geek` 插件暂缓。v43 更新改用引擎 `pluginManager/updateBundle`（先检查兼容性，HMR 失败恢复旧版本）；构建脚本审批仍走 replace 路径。`.tgz` 导入改为识别 Termux 的 `$HOME/.local/share/dsh-geek/engine`。真实 registry 更新和 `.tgz` 导入仍未做设备验收。v44 恢复 `native-ui/native-stream` 并加默认关闭的原生界面总开关；Cordis 动态面板只保留 DSH Web 外链。v45 增加本机 Cordis 动态插件总开关，默认关闭时禁用 host/client runner、Web 面板与 preset inspect 工具；动态面板仅通过官方 DSH Web 使用，不纳入单 APK 原生验收。v46 修复单 APK 的插件配置桥：v45 原地升级后本机插件详情页出现「设置」，手机控制 schema 表单可读且写入 profile patch。v65 官方市场更新到 `@ccch1mneyyy/dsh-media` 0.3.3（官方，可安装），Geek 走通用插件配置表单，尚未在 test1 安装验收。 |
| Cordis 动态面板 | ⊗ | 原生面板已收口：v44 去掉 All Features 的原生 Cordis 页，v45 本机总开关默认关闭，关闭时禁用 host/client runner、Web 面板与 preset inspect 工具；原生端不提供，需要时开启总开关后仅通过官方 DSH Web 查看，不作为单 APK 原生验收项。 |
### Web、远程与导出
| 功能 | 状态 | 现状 |
| --- | --- | --- |
| 官方 DSH Web 模式 | ✓ | v34 从原生抽屉 Switch to Web 打开 WebView；页面加载当前会话的官方 Web UI（Chat/Trajectory、历史、输入框），720x1280 手机布局正常。在 Web 端发送 `Reply only WEB-V33-OK`，2 秒内返回精确 `WEB-V33-OK`；会话成为 4 turns / 7 steps，模型 `deepseek-official / deepseek-flash / low`。控制台有两条非致命 TypeError，页面功能未受影响。回程用存储的 `ui.mode`，未点 App 内 Switch mode。v20 的空白/Preview 问题在该流程中未复现。 |
| SSH 主机、Termux OpenSSH、远程 Web | ✓ | v38 密码登录和远程 Web 通过。v48：导入 Ed25519 私钥登录 `root@192.168.31.222`，首次信任 `ED25519 SHA256:wHPk3Dk2VgTEbvZ4VX9C89bYTWeQXv0LAfdXTjwq0Mg`，托管 DSH 启动并打开远端 Web；替换主机密钥后报告 Host fingerprint changed 和新指纹 `SHA256:Br0NnIQO37f8lJObF2p2oEt88tWH2AW70kW9JsFy9nA`；恢复原密钥可重连。阻断该地址显示 `192.168.31.222:22 isn't responding`，解除后重新打开主机恢复。按验收决定，手动重连即算通过；不要求自动 SSH 重连循环。 |
| 导出对话日志、分享、备份/恢复 | ◐ | v33 `/export` + Save to Downloads 得到 23,328 字节 ZIP（`session.v4.jsonl` 83 行）；v37 分享卡 PNG 1,170x1,082、`.dshgeek`、HTML、Markdown、30 天加密链接和回放/继续聊均通过。v48：30 天链接外部 WebView 接收端渲染回放/工具卡，Delete 后外部页面显示 expired or deleted；7 天链接显示 Dec 20 到期。v38 Geek Remote 页仍无会话备份/恢复和配置分享入口，因此本组保持 ◐。 |
| 手机控制/Android shell | ⊗ | v51 已移除 Geek 的手机操控/无障碍入口和原生服务，本机不注入原版手机工具；不属于 PRoot 替代范围。需要真机控制时使用可选社区插件，不计入本组。 |
| android-control-mcp 手机控制插件 | ✓ | 可选插件 0.4.2：test1 覆盖无线 ADB 自动发现、Shizuku/rish（uid 0）和 ADBKeyboard 中文输入；真机 Xiaomi 22041216C/A15 用 root 后端完成 backend_status、info、ui_dump、tap、中文输入、screenshot、back 和打开 Termux。真机无线配对与真机 Shizuku 未重复。 |

## 前端与附加功能

### 首启、宿主与终端
| 功能 | 状态 | 当前适配情况 |
| --- | --- | --- |
| Flutter 首启、跳过模型配置进入本机页面 | ✓ | Android 15 客体实测。 |
| 干净安装后准备本机引擎 | ✓ | v19 从无 `com.termux` 开始，自动准备 bootstrap、Node、DSH。v20 自动流程两次停在 `artifacts`；v22 允许把两个固定制品放入 `$PREFIX/tmp/local-artifacts` 后由同一安装脚本校验并发布，实测从启动到 `complete` 约一分钟（包已就绪时）。不依赖缓存的 GitHub 自动下载仍不稳，见 v22 收据。 |
| 断网失败、恢复网络后点启动重试 | ✓ | v19 先失败在软件源阶段，恢复后进入 `Running`。v20 的两次重试仍停在上述 GitHub 附件停滞，未形成一次成功自动重试。 |
| 手动启动、状态/日志、确认停止、冷启动复用 | ✓ | v19 检查 UI 和进程退出；v20 原地升级后启动通过。v20 干净安装再测确认停止后两个 Node 进程消失，重新启动后 `authenticated direct Termux ready`、`Running`，dsh.log 可读。 |
| 自动启动开关、Restart 按钮、后台通知和 OEM 保活 | ✓ | v48：开启「Start when DSH Geek opens」后 force-stop/重启显示 Starting 并运行；授权后出现引擎常驻通知，后台 SLOWSTREAM 结束发布「Completed · SLOW-A…」；Background running 页含静音音频/粗略定位、引擎通知、最近任务锁定和 vivo/Xiaomi/Huawei/OPPO/Samsung 指引。 |
| 安装或 dpkg 事务中途被杀后恢复 | ? | 本地测试了取消和重试，未在客体真实 dpkg 事务中注入中断。 |
| 原版 Ubuntu/PRoot、直接启动选项与回退 | ⊗ | Geek 固定走 Termux Node；原版 Ubuntu/PRoot 与运行时回退入口已收口，不保留。 |
| 安全模式、最近可用恢复、引擎重置/卸载 | ⊗ | Geek 收口原版控制路径，由 Termux prefix 自行管理；原版安全模式、最近可用和引擎重置入口不提供；不等于 Android 卸载 APK。 |
| 自定义启动环境、将手机共享存储绑定给引擎 | ✓ | v26 完成存储桥；v22 建立 `~/storage` 映射。v48 增加 `<workspace>/launch.env`（Files 可编辑）：`KEY=VALUE` 行在引擎启动时注入，保留变量和非法键被忽略；实测 `P2_LAUNCH_ENV=READY-48` 进入引擎进程且 `HOME` 不变。 |
| 将 App 诊断写给引擎 | ✗ | Geek 本机路径没有原版诊断发布；这不影响基础运行日志。 |
| Flutter 会话终端、单 PTY、Termux 分区 | ✓ | v22 在 Standard preset 挂载 `persistent-shell`，并修补 subprocess-local 的 Android 平台检查；Terminal 页显示 bash 标签，实际执行工具链命令。v39 分流 AI 对话 / Termux 会话，新会话从 Termux home 开始。v40 把左栏拆成 `Termux 终端` / `AI 会话` 两个可收缩分区；一个 Termux 会话只保留一个 PTY（无 tab、无 +），旧多 tab 会收敛。v41 让 AI 活动列表只保留归档，永久删除只在归档页出现；Termux 长按「删除会话」或 `exit` 会关闭所有 PTY、清标记并移除左栏行，不进入归档。v42 已给本机 Host 补上接缝，Termux 和归档页永久删除均可用；v43 让 Termux 行支持置顶/移入文件夹/多选，含 PTY 的选择不能归档。多标签 AI 终端和后台长跑未重复验收。 |
| 原生 Termux 界面、Bash、标准 prefix | △ | 早期客体验证原生 PTY，v20 在原生终端运行了同 UID 夹具；未验证 Flutter 工作区到终端的完整入口。 |
### 对话、会话、模型与权限
| 功能 | 状态 | 当前适配情况 |
| --- | --- | --- |
| 新建聊天、发送文本、显示真实 DeepSeek 回复 | ✓ | v19 正常输入及发送，返回 `88888`；v20 在全新客体上重发同一提示，仍在 1.5 s 内返回精确 `88888`。 |
| 聊天抽屉、重新打开已有回复 | ✓ | v19 实测；v20 升级后读回 `88888`；v20 干净安装的新会话同样可从抽屉重开并保留内容。 |
| Markdown、代码块、表格、工具卡、步骤折叠、轨迹/上下文 | ✓ | v48：标题、粗斜体、行内代码、链接、列表、引用、dart 代码、表格和公式全部渲染；工具卡展开为 Read mention-test.txt；turn trajectory 显示 Model/Tools/Thinking/Read/usage。 |
| 流式分片、生成中断线后 Flutter 自动续接 | ✓ | v47 P1：会话记录 6 个 stream chunk；流式中途 REJECT 引擎端口 3 s，同一回合 5.3 s 内完整结束。 |
| 停止当前回合、插话、排队、编辑或取消待发消息 | ✓ | v48：QUEUED-TWO 排队行含 Steer/Send now/Undo，Undo 撤回到输入框；STEER-ONE 作为插话进入当前回合；长按发送选 Interrupt and send，VERYLONG 在 51 s 显示 Interrupted 并启动 INTERRUPT-THREE。Stop 已由 v20 验证。 |
| 草稿、外接键盘、复制、引用、重新生成、编辑重发及版本切换 | ✓ | v48：DRAFT-KEEP 切换会话/force-stop 后保留；长按 → Quote 生成引用条；Regenerate 到 2/2 并在 1/2、2/2 切换；Edit and resend 后发 STEER-ONE-EDITED 到 3/3。外接键盘未重复验收。 |
| `/` 命令、`@` 引用、快捷提示 | ✓ | v48：`/` 面板显示 New chat/Model/Compact/Permission/Plan/Goal，`/new` 执行；会话内 `@` 列出 docs/、mention-test.txt 和会话，选择文件生成引用 chip，发送气泡显示 File: mention-test.txt。 |
| 会话创建、列表、历史/状态、改名、归档和取消归档 | ✓ | v20 Flutter 实测新建、列表、重开、改名、归档；搜索找到归档项后 Restore and open 取消归档并打开。重开后 Interrupted 等回合状态仍在。 |
| 会话搜索、分叉、置顶、分组、过滤与排序 | ? | v20 实测搜索、Branch here 分叉和 Pin；文件夹分组、过滤和排序尚未逐项验收。 |
| 永久删除会话 | ✓ | v41 把永久删除收进归档页；v42 给本机 dsh-termux 补上删除接缝，AI 归档页可真正删除并 tombstone，Termux 长按删除/exit 直接清理。 |
| DeepSeek API Key 输入、保存、同步、清除 | ✓ | v19 实测遮蔽表单、引擎凭据出现与清除；v20 再次完成输入、保存、引擎同步和清除，结束时 Account 显示 Not set，引擎 `.credentials.yaml` 为 `refs: {}`；未记录密钥值。 |
| DeepSeek 账号/扫码登录、账户信息、余额 | ? | v20 Account 页用已保存 Key 显示了余额，但账号/扫码登录本身未验收；API Key 登录不代表账号模式。 |
| 切换模型、思考强度、默认模型、增删自定义模型渠道 | ✓ | v31 实测：`V4 Pro / Max` 新聊天真实回合记录 `deepseek-official / deepseek-v4-pro / max`；会话内切到 `V4.1 Flash / Low` 后记录 `deepseek-official / deepseek-flash / low`（1.9 s）。新增自定义 OpenAI 兼容渠道 `DeepSeekCustom`（`https://api.deepseek.com/v1`），发现 2 模型、`Test connection` 显示 `Connected · Listed 2 models`，实际回合记录 `custom-deepseekcustom / deepseek-flash / low`（3.3 s）。引擎重启和重新 provision 后 Key、渠道与最后选择保留。删除渠道后旧 last-choice 会提示重新选择；按官方 DSH 仅保留 last-choice 默认，DSH Geek 的固定默认 UI 已删除。 |
| 原版 OpenAI/ChatGPT 订阅登录集成 | ✗ | Geek 本机启动不挂原版 app-auth。Claude 订阅接入未验收，不作同等判定。 |
| 个性化、Agent 预设与原版视觉回复 | ? | 通用设置 API 可读；未验证手机端配置及实际渲染，原版启动注入未启用。 |
| 权限预设、等待/拒绝/允许一次 | ✓ | v20 Flutter 实测权限页三档预设；工作区内写工具自动通过，越界 shell 触发审批卡。Decline 使引擎记录 `approval/decided: rejected`、目标文件不存在；Allow once 记录 `allowed-once`、目标文件字节精确。长时间挂起仍由后端/离线用例覆盖。 |
| Agent 提问卡、规划、目标、待办、后台任务、取消工作 | ? | 未逐项执行独立测试。 |
| Skills、子代理/团队谱系、任务和消息 | ◐ | v32 实测 `/v32-test` 出现在新会话 Skills 页并实际调用成功（模型回复 `V32-SKILL-OK`）；普通子代理派出 2 个、Chat details 显示 `Subagents 2` 和两个 Completed 子会话。Agent Team 未通过：要求 2 个 teammates + shared task 后只生成两个 continuable 子会话（均回复 `TEAM-V32-OK`），Agent Team 页仍 `Members 0 / Tasks 0`，Lead 的 `agentTeam.tasks` 为空。已打开的旧会话看不到热新增技能，需要新会话。 |
| 自动化任务：新建、定时、编辑、执行历史及授权 | ✓ | v32 用编辑器新建 `V32Automation`（Daily 09:00，指令 `Reply with V32-AUTOMATION-OK`），详情显示 Active/Next Tomorrow 09:00；Run now 后 `schedule.json` 记录 delivery，链接会话第二轮返回 `V32-AUTOMATION-OK`；重新打开详情 Run history 显示 Today 22:48；改名并删除成功。授权由用户显式 Create 承担，未出现额外审批卡；模型创建的 RRULE 在编辑器显示为 Custom。未来定时触发未等待。 |
### 工作区、文件与扩展
| 功能 | 状态 | 当前适配情况 |
| --- | --- | --- |
| 工作区添加、改名、会话关联、取消登记 | ◐ | v20 完成添加/切换/改名/置顶和会话关联；v48 完成添加 ~/workspace、Manage workspaces、建组 P2Group 并归组；Remove workspace 确认「Folder and chats stay」，列表清空而目录保留。 |
| 目录选择、建目录、文件列表、正文读取 | △ | 客体 RPC 验证列表和精确字节；未验证完整原生页面链。 |
| 文件编辑、交付下载、代码/文档/PDF/媒体预览 | ✓ | v35 修复下载；v43 增加文本编辑/建目录和 Termux 私有路径回退。v48：preview-test.png 打开图片预览（Save to Photos/Share/More），preview-test.pdf 渲染 Page 1/1，WAV 打开 0:02 播放器，MP4 打开 0:02 视频播放器与 Open in another app。 |
| 聊天文件附件：二进制、Base64 暂存 | ✓ | v20 Flutter 通过系统文件选择器（Add image or file > File）选择文本附件并发送；引擎发布到 `attachments/v1/files`，模型精确读回 `ATTACHMENT-FILE-OK-2026`。去重与损坏拒绝仍是后端结果。 |
| 聊天图片：上传、规范化、读回 | ✓ | v20 Flutter 用同一文档选择器发送 64x64 PNG；引擎存到 `attachments/v1/objects`，`read_image` 读取后模型正确描述红白红图像。Photo Picker/相机、预览和视觉模型其他输入未验。 |
| 用远程 `workspace.upload.open` 直接写进本机工作区 | ✗ | stock 本机 HTTP 无此路由；与聊天附件暂存是不同机制。 |
| Provider、设置、Cordis 插件/Bundle 清单 | △ | 基础清单与配置描述 RPC 通过；未将其等同完整 Flutter 插件管理。 |
| 插件市场、导入 `.tgz`、启停、安装、更新、卸载 | ◐ | v33 在 Plugin market 安装社区 `Skin care` 0.3.1，pnpm 10.26.2 写入本机 web profile，详情转为 Manage；Enable 开关可移除/恢复 bundle；Uninstall 在撤销窗口后删除依赖和 `node_modules`。v34 检查唯一官方市场插件 `@ccch1mneyyy/dsh-media` 0.3.1：它要求 DSH 0.2.1-rc.4 || 0.2.2-rc.1，当前 0.2.2-rc.5，页面明确显示不兼容，未强制安装。v65 市场更新到 `dsh-media` 0.3.3（官方，可安装），Geek 配置走通用插件表单，尚未在 test1 安装验收。社区 `Made for DSH Geek` 插件按用户决定暂缓；更新、`.tgz` 导入和插件重启后行为仍未验。 |
| Go 原生插件卡、面板、操作、流、完整 bridge 配置 | ⊗ | Geek 不启用 `/dsh-geek/v1/*` bridge，相关卡片、面板、操作和流不提供；这是收口项，不是待修缺口。 |
| 插件媒体生成、插件插槽、推理翻译 | ? | 未验收各自宿主和插件依赖；图片附件不是图片生成。 |
### 手机、连接与独立功能
| 功能 | 状态 | 当前适配情况 |
| --- | --- | --- |
| Android Agent 读屏、点击、输入、后台不打扰和手机技能 | ⊗ | v51 在 Geek 移除手机操控/无障碍设置入口和原生服务，本机也不注入原版手机工具；真机 Android 控制另由可选社区插件覆盖，不计入本组。 |
| Go bridge 语音接口和原版语音启动注入 | ◐ | v66 不走 `/dsh-geek/v1/*` HTTP bridge，改为在 `@dsh-geek/native-rpc` 提供 `geek/speech/status\|tts\|asr`，经引擎官方 `ctx.deepseekAuth`（账号优先，其次 API Key）调用 `/v1/tools/*`；Dart 侧 native carrier 走 `EngineDeepSeekSpeech`。引擎探针、122 项语音单测、构建和 test1 v66 安装通过；test1 登录账号下朗读 “SPAWNED” 实际播放 2.04 s（AudioTrack 24 kHz），语音输入走到云端转写并因虚拟麦静音返回空结果，通话页可打开/挂断。上游账号 token 直测 `/v1/tools/tts` 与 `/v1/tools/asr` 均 200。真实人声输入、系统识别与其他 TTS 路径待验收。 |
| 系统语音输入、其他 TTS 路径、通话及锁屏通话 | ? | 语音设置、通话按钮与官方语音输入 bundle 入口保留；系统语音输入/锁屏通话仍未在 test1 验收。 |
| 官方 WebView 模式、同会话切换、手机网页布局 | ✓ | v34 从原生抽屉点 Switch to Web，WebView 打开官方 DSH Web 的当前会话；页面显示 Chat/Trajectory、历史回合和输入框。在 Web 端发送 `Reply only WEB-V33-OK`，2 秒内返回精确 `WEB-V33-OK`；会话变为 4 turns / 7 steps，模型仍为 `deepseek-official / deepseek-flash / low`。720x1280 手机布局正常。WebView 控制台有两条非致命 TypeError，页面功能未受影响；回程用存储的 `ui.mode` 切回原生，未点 App 内 Switch mode 回程。 |
| SSH 主机列表、Termux OpenSSH 启动与远程 Web | ✓ | v38 密码登录和远程 Web 通过。v48：导入 Ed25519 私钥登录 `root@192.168.31.222`，首次信任 `ED25519 SHA256:wHPk3Dk2VgTEbvZ4VX9C89bYTWeQXv0LAfdXTjwq0Mg`，托管 DSH 启动并打开远端 Web；替换主机密钥后报告 Host fingerprint changed 和新指纹 `SHA256:Br0NnIQO37f8lJObF2p2oEt88tWH2AW70kW9JsFy9nA`；恢复原密钥可重连。阻断该地址显示 `192.168.31.222:22 isn't responding`，解除后重新打开主机恢复。按验收决定，手动重连即算通过；不要求自动 SSH 重连循环。 |
| DSH Remote 配对、LAN/P2P/TURN/中继及其 Web 模式 | ⊗ | v38 移除 Geek Remote 页和宿主切换器，改由 Termux OpenSSH 承担远程主机；v37 的 LAN/Relay 与备份记录仅作历史。已收口，不再作为当前版本能力。 |
| 对话分享卡、加密链接、Markdown/HTML/`.dshgeek` 导出 | ✓ | v37 已完成导出/加密。v48：创建 30 天链接 `go.chimneys.ai/c/QWYs5es1OA`（Expires Jan 12, 2027）和 7 天链接 `2wKgJdksUn`（Expires Dec 20）；外部 WebView 接收端渲染回放和 TOOLTEST 工具卡；Delete 后外部页面显示 This link has expired or was deleted。未等待真实 7 天到期，删除和过期走同一缺失内容路径。 |
| 分享回放、继续聊、ZIP 日志、备份/恢复和配置分享 | ◐ | v37 `.dshgeek` 的 Preview 回放、Android VIEW → `Continue chat` 新会话、`/export` ZIP（23,328 B，`session.v4.jsonl` 83 行）继续有效。v38 Geek Remote 页不再提供会话备份/恢复和配置分享入口；备份恢复只在 v37 历史记录中通过。 |
| Deepy/鲸娘、Live2D 伙伴小屋、桌面悬浮、轻量伙伴和工坊 | ⊗ | Geek 已删除宠物/鲸屿资产、设置入口和桌面悬浮服务；伙伴引擎侧不作为本版功能，不再作为待验收项。 |
| 引擎侧伙伴记忆/召回、任务、屏幕历史与信号 | ⊗ | Geek 不接 Go bridge 的伙伴记忆、任务和屏幕信号；与宠物/鲸屿收口一致。 |
| 酒馆：角色卡、群聊、舞台、故事导出和备份 | ⊗ / ? | v67 起 Geek 构建从抽屉模式切换、启动模式、首启、主机面板和页面链接摘除酒馆/伙伴小屋入口并强制工作模式；独立模型请求路径不由本机聊天验收覆盖。 |
| DS Bot、社区和论坛 | ⊗ / ? | v67：Geek 构建社区页改为官方 DeepSeek Harness 社区（GitHub Discussions、官方仓库、官网），隐藏论坛入口并停用 DSH Geek community.json 拉取；DS Bot 仍为独立主机插件，未验收。 |
| 主题、壁纸、图标、启动动画、语言、横屏和平板布局 | ◐ | v53 已验证主题页、官方桌面图标四款（官方/夜幕/霜白/墨）和启动画面默认预览；壁纸、语言、横屏和平板布局仍未逐项验收。 |
| 系统通知、快捷方式、磁贴、震动、权限、隐私与统计 | ? | 未逐项验证系统集成；引擎关闭遥测不证明 App 统计也关闭。 |
| 原版 App 自更新 | ⊗ | Geek 改用本仓库 Release 的 update.json；v52/v53 自动与手动检查通过，原版安装机制不沿用。 |

## 当前未完全打通项（摘要）

### 官方核心（3 组 ◐）

1. **子代理/团队谱系、任务和消息**：普通子代理通过；Agent Team 面板仍为空，需新会话继续验收。
2. **插件列表、安装、启停、更新、卸载**：市场安装/启停/卸载通过；真实 registry 更新、`.tgz` 导入和官方 `dsh-media` 0.3.3 在 test1 的安装验收未完成。Cordis 动态面板已收口，仅通过官方 DSH Web 使用，不纳入原生验收。
3. **导出对话日志、分享、备份/恢复**：导出、分享卡、链接和 ZIP 日志通过；备份/恢复与配置分享入口已移除，需按官方插件渠道重新确认。

### 前端/附加功能中的明确缺口

- **✗ 当前未接通**：将 App 诊断写给引擎；原版 OpenAI/ChatGPT 订阅登录集成；远程 `workspace.upload.open` 直接写本机工作区。
- **△ 仅后端通过**：原生 Termux 界面/Bash/标准 prefix 完整 Flutter 链；目录选择/建目录/文件读取完整页面链；Provider/设置/Cordis 插件清单完整管理。
- **? 待验收**：dpkg 事务中断恢复；会话分组/过滤/排序；DeepSeek 账号扫码/账户信息/余额；个性化/Agent 预设/视觉回复；Agent 提问卡/规划/目标/待办/后台任务/取消；插件媒体生成/插槽/推理翻译；系统语音输入/其他 TTS/通话/锁屏通话；系统通知/快捷方式/磁贴/震动/权限/隐私/统计。
- **保留的附加功能尾部**：语音（TTS 已真机播放；ASR、真人输入、系统语音和其他通话路径待验收）；分享回放/备份与配置分享；主题/壁纸/语言/横屏/平板布局。

## 已主动收口项（不计入待修缺口）

- PRoot Ubuntu、运行时回退、安全模式/最近可用/引擎重置。
- 手机原生无障碍控制/读屏/悬浮窗服务（可选社区插件另行覆盖）。
- DSH Remote 配对与 LAN/P2P/TURN 中继（改用 Termux OpenSSH）。
- 宠物/鲸娘/Live2D/悬浮伙伴及引擎侧伙伴记忆。
- 酒馆与 DS Bot/社区论坛入口（界面已摘除；独立主机后端列为 `⊗ / ?`）。
- Go 原生插件桥接面板、Cordis 原生动态面板（仅保留官方 Web 使用路径）。
- 原版 App 自更新（改用本仓库 GitHub Release 与 `update.json`）。
