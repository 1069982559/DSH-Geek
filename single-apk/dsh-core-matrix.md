# DSH 核心功能验收与 Termux 原生适配

**上游基线：DSH 官方**（[DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness)，官方 `@deepseek-ai/dsh` 0.3.0-rc.2）。本仓库 `export/upstream-revision` 固定的 `ccch1mneyyy/dsh-Go` 提交只是前端初始源码和补丁基线；DSH Go 是社区旁支，不是上游。DSH Go 独有功能不作为官方能力，Geek 已主动收口者标 ⊗。

本清单从 2026-12-10 起作为验收优先顺序：先验收官方 DSH 引擎/协议本身的会话、工作区、文件、工具、权限、模型、技能、子代理、自动化、插件、Web/远程；DSH Go 旁支前端扩展（宠物、酒馆、社区、DS Bot、主题、语音、分享卡等）暂缓，不因界面存在而算通过。

对象仍是 Android ARM64 单 APK + Termux 私有 prefix，不以 PRoot 为默认前提。前端适配清单见 [frontend-matrix.md](frontend-matrix.md)。

| 标记 | 判定标准 |
| --- | --- |
| ✓ | 已在这条单 APK 线上完成实际 Flutter/引擎操作并留下证据。 |
| ◐ | 部分通过；已跑通的子项和未跑通的子项都写明。 |
| ⊗ | Geek 主动屏蔽、替换或删除，属于收口项，不计入待修缺口。 |
| ✗ | 未主动收口，但当前版本明确不可用，或本机缺少必要后端。 |
| ? | 证据不足，不能算通过，也不能判死。 |

证据：[v65 abwrap 沙箱与官方媒体收口](tests/v56-native-rpc-spike.txt) · [v55 dsh-termux 0.3.0-rc.2-termux.2](tests/v55-dsh-030-termux2.txt) · [v54 dsh-termux 0.3.0-rc.2 后端升级](tests/v54-dsh-030.txt) · [v53 官方 Harness 品牌与 DSH Geek 仓库](tests/v53-official-harness-brand.txt) · [v52 社区名称、官方图标与仓库更新](tests/v52-community-updates.txt) · [v51 清理与输入区元信息](tests/v51-no-custom-backup.txt) · [v48 P2 验收](tests/v48-p2.txt) · [v47 离线核心与首次启动](tests/v47-offline-core.txt) · [v46 原生插件配置表单](tests/v46-native-config-form.txt) · [v45 Cordis 动态插件本机开关](tests/v45-cordis-switch.txt) · [v43 Agent Team、文件编辑与插件更新](tests/v43-agent-team-files-plugins.txt) · [v42 本机 Termux 删除接缝](tests/v42-termux-delete-seam.txt) · [v41 归档后删除与 Termux 直接删除](tests/v41-archive-delete.txt) · [v40 Termux 分区、单 PTY 与结束会话](tests/v40-termux-sections.txt) · [v39 Termux 会话与 AI 会话并列](tests/v39-termux-sessions.txt) · [v38 Termux OpenSSH 远程主机](tests/v38-termux-ssh-host.txt) · [v36 官方 SSH 远程主机](tests/v36-ssh-host-guest.txt) · [v35 工作区文件下载与官方会话导出](tests/v35-local-files-guest.txt) · [v34 官方 DSH Web 与官方插件检查](tests/v34-official-web-guest.txt) · [v33 插件与 npm/pnpm 审批](tests/v33-plugins-pnpm-guest.txt) · [v32 技能、子代理/团队与自动化](tests/v32-skills-subagents-automation-guest.txt) · [v31 模型切换、思考深度与自定义渠道](tests/v31-model-guest.txt) · [v30 存储桥与包审批](tests/v30-storage-package-guest.txt) · [v22 Flutter 终端与存储验收](tests/v22-flutter-guest.txt) · [v20 Flutter 验收](tests/v20-flutter-guest.txt) · [v20 后端回归](tests/v20-backend-guest.txt) · [v19 干净安装](tests/v19-first-run-guest.txt)。

v51 只改本机 Geek 构建的 UI、安装清单和打包资产：所有会话输入下的模型/工作权限胶囊、隐藏设置里的权限/手机操控/宠物/3D 鲸屿入口、移除手机无障碍与宠物悬浮服务、去掉宠物/鲸屿资产、默认关闭自动更新检查，并移除 DSH Go 自带的远程备份页和 Geek 的配置分享入口；不改变 DSH 引擎协议、Termux 后端或远端主机能力。单独记录以便区分核验收据与前端清理。

## DSH 核心功能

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
| 模型切换、思考强度、默认模型、自定义渠道 | ✓ | v31 用保留的临时 Key 实测。Models → New chat defaults 设 `V4 Pro / Max`，新聊天命中并记录 `deepseek-official / deepseek-v4-pro / max`；会话内切到 `V4.1 Flash / Low`，下一轮记录 `deepseek-official / deepseek-flash / low`（1.9 s）。新增 OpenAI 兼容渠道 `DeepSeekCustom`（`https://api.deepseek.com/v1`）发现 2 个模型，测试连接 `Connected · Listed 2 models`，实际回合记录 `custom-deepseekcustom / deepseek-flash / low`（3.3 s）。引擎重启和重新 provision 后 Key、渠道与最后选择保留。按官方 DSH 默认模型语义仅保留 last-choice；Geek 前端已删除 DSH Go 的固定默认 UI 与 `rememberLastSelection` 处理；删除渠道后旧最后选择会提示重新选择。 |
| 技能列表与调用 | ✓ | v32 在 `$DSH_HOME/skills/v32-test/SKILL.md` 写入测试技能；新会话的 Skills 页显示 `/v32-test`，点“Use in chat”把 `/v32-test ` 放进输入框，发送后模型精确回复 `V32-SKILL-OK`（1.4 s、1 step、10.2K tokens，会话 `session-6f66889b`）。已打开过的旧会话不会立刻看到新技能，需要新会话；且页面提示 `~/.dsh` 与实际 `$DSH_HOME/skills` 不一致。 |
| 子代理/团队谱系、任务和消息 | ◐ | 普通子代理通过：模型用 `subagent` 派出 2 个，Chat details 显示 `Subagents 2`，两个子会话分别 `Completed`，标签、父会话和结果可查。Agent Team 未通过：要求“2 teammates + shared task”后只生成两个 continuable 子会话（`Team marker reply A/B`，均回复 `TEAM-V32-OK`），Lead 的 `agentTeam` 仍是 `tasks: []`，Agent Team 页仍是 `Members 0 / Tasks 0`。v43 页面在实验 bundle 缺失时改为直接开启内置 `agentTeams/setEnabled` 并刷新投影；模型实际派出 teammate/任务仍需新会话验证。 |
| 自动化新建、定时、编辑、历史、授权 | ✓ | v32 用编辑器新建 `V32Automation`（`Reply with V32-AUTOMATION-OK`，Daily 09:00），详情显示 Active、Next Tomorrow 09:00；Run now 后 `schedule.json` 记录 delivery，链接会话第二轮返回 `V32-AUTOMATION-OK`；重新打开详情后 Run history 显示 Today 22:48；改名到 `V32AutomationEdited`、删除后 `tasks: {}`。创建由用户显式点击 Create 承担授权，未出现额外审批卡；模型创建的 RRULE 在编辑器显示为 Custom。 |
| 插件列表、安装、启停、更新、卸载 | ◐ | v33 预装 pnpm 10.26.2 后，Plugin market 安装社区 `Skin care` 0.3.1 到本机 web profile，Enable 开关和 Uninstall 通过。v34 检查唯一官方市场插件 `@ccch1mneyyy/dsh-media` 0.3.1：它要求 DSH 0.2.1-rc.4 || 0.2.2-rc.1，当前 0.2.2-rc.5，详情页明确显示不兼容，未强制安装；原生页面没有版本豁免入口。社区 `Made for DSH Go` 插件暂缓。v43 更新改用引擎 `pluginManager/updateBundle`（先检查兼容性，HMR 失败恢复旧版本）；构建脚本审批仍走 replace 路径。`.tgz` 导入改为识别 Termux 的 `$HOME/.local/share/dsh-go/engine`。真实 registry 更新、.tgz 导入和 Cordis 动态面板仍未做设备验收。v44 恢复 `native-ui/native-stream` 并加默认关闭的原生界面总开关；Cordis 动态面板只保留 DSH Web 外链。v45 增加本机 Cordis 动态插件总开关，默认关闭时禁用 host/client runner、Web 面板与 preset inspect 工具；开启路径已验证写回空 patch 和引擎重启，真实动态面板仍未验收。v46 修复单 APK 的插件配置桥：v45 原地升级后本机插件详情页出现「设置」，手机控制 schema 表单可读且写入 profile patch。v65 官方市场更新到 `@ccch1mneyyy/dsh-media` 0.3.3（官方，可安装），Geek 走通用插件配置表单，尚未在 test1 安装验收。 |
| Cordis 动态面板 | ? | v33 打开页面显示空态“No dynamic plugins yet”；未加载或操作动态面板。v45 的本机总开关默认关闭，关闭时 DSH Web 侧栏不再出现 Cordis，且在引擎重启后保持；开启后仅验证了 patch 清空和引擎重启，真实动态插件面板仍未操作。 |

### Web、远程与导出

| 功能 | 状态 | 现状 |
| --- | --- | --- |
| 官方 DSH Web 模式 | ✓ | v34 从原生抽屉 Switch to Web 打开 WebView；页面加载当前会话的官方 Web UI（Chat/Trajectory、历史、输入框），720x1280 手机布局正常。在 Web 端发送 `Reply only WEB-V33-OK`，2 秒内返回精确 `WEB-V33-OK`；会话成为 4 turns / 7 steps，模型 `deepseek-official / deepseek-flash / low`。控制台有两条非致命 TypeError，页面功能未受影响。回程用存储的 `ui.mode`，未点 App 内 Switch mode。v20 的空白/Preview 问题在该流程中未复现。 |
| SSH 主机、Termux OpenSSH、远程 Web | ✓ | v38 密码登录和远程 Web 通过。v48：导入 Ed25519 私钥登录 `root@192.168.31.222`，首次信任 `ED25519 SHA256:wHPk3Dk2VgTEbvZ4VX9C89bYTWeQXv0LAfdXTjwq0Mg`，托管 DSH 启动并打开远端 Web；替换主机密钥后报告 Host fingerprint changed 和新指纹 `SHA256:Br0NnIQO37f8lJObF2p2oEt88tWH2AW70kW9JsFy9nA`；恢复原密钥可重连。阻断该地址显示 `192.168.31.222:22 isn't responding`，解除后重新打开主机恢复。按验收决定，手动重连即算通过；不要求自动 SSH 重连循环。 |
| 导出对话日志、分享、备份/恢复 | ◐ | v33 `/export` + Save to Downloads 得到 23,328 字节 ZIP（`session.v4.jsonl` 83 行）；v37 分享卡 PNG 1,170x1,082、`.dshgo`、HTML、Markdown、30 天加密链接和回放/继续聊均通过。v48：30 天链接外部 WebView 接收端渲染回放/工具卡，Delete 后外部页面显示 expired or deleted；7 天链接显示 Dec 20 到期。v38 Geek Remote 页仍无会话备份/恢复和配置分享入口，因此本组保持 ◐。 |
| 手机控制/Android shell | ⊗ | v51 已移除 Geek 的手机操控/无障碍入口和原生服务，本机不注入原版手机工具；不属于 PRoot 替代范围。需要真机控制时使用可选社区插件，不计入本组。 |
| android-control-mcp 手机控制插件 | ✓ | 可选插件 0.4.2：test1 覆盖无线 ADB 自动发现、Shizuku/rish（uid 0）和 ADBKeyboard 中文输入；真机 Xiaomi 22041216C/A15 用 root 后端完成 backend_status、info、ui_dump、tap、中文输入、screenshot、back 和打开 Termux。真机无线配对与真机 Shizuku 未重复。 |

## PRoot → Termux 对照

DSH Go 社区分支的 Android 本机引擎默认在 PRoot Ubuntu 里运行 Node 和 Linux 工具；DSH 官方上游本身不提供 Android 单 APK/PRoot 运行时。本项目以官方 DSH 0.3.0-rc.2 引擎/协议为基线，用 Termux 私有 prefix 直接完成同样能力，避免 PRoot 的启动、rootfs、硬链接和兼容层成本。

| DSH Go 旁支 / PRoot 用法 | Termux 原生方案 | 决策 | 说明 |
| --- | --- | --- | --- |
| PRoot Ubuntu 24.04 + Node | Termux 私有 prefix + Node 24 | 采用 | 已运行；无需 rootfs。 |
| PRoot/tawcroot 启动与回退 | 直接启动 Termux Node | 采用 | 单 APK 已有 DirectHost；不保留 PRoot 回退。 |
| Ubuntu 内 apt 工具 | Termux apt（同一 prefix） | 推荐 | 安装会改系统，需审批；包集合待定。 |
| 默认 `/bin/bash` | `$PREFIX/bin/bash` | 已解决 | 终端真正缺口是 Standard preset 未挂载 terminal-bash 加 subprocess-local 不认 Android；两处补丁后 v22 bash 标签正常。 |
| git、python、pip、rg、jq、tmux | Termux 对应包 | 已决定预装 | 已写入 install.bash；代价是首次下载/磁盘增加，需重建后测量。 |
| PRoot 硬链接模拟 | v20 copy + no-clobber rename | 已替代 | 附件发布已验证，比 PRoot 硬链接兼容更直接。 |
| Linux 二进制/发行版专属包 | Termux/Bionic 包；必要时 glibc 兼容层 | 建议不用 PRoot | Termux 本身已是 Bionic，性能最佳。OpenCode for Termux 的做法是安装 `glibc-repo`/`glibc` 后再跑 glibc 二进制，比 PRoot Ubuntu 更轻；PRoot 只作为最后手段。 |
| 存储授权与 `~/storage` | 自定义授权+symlink（参考 termux-setup-storage） | 已实现 | DirectHost 在已授权时自动建 `~/storage/shared` 等链接；v22 App 终端实测写 `/sdcard/Download` 成功。SAF 仅做导入导出。权限页开关待修。 |
| 沙箱（bwrap/Landlock） | Android 无可用后端 | 已决定 | 保持 fail-closed + 逐次 danger-full-access 审批，不做路径白名单沙箱；性能和管理都更简单。 |
| `/sdcard` 映射 | 自定义权限+symlink 或 SAF | 已实现 | 标准 `termux-setup-storage` 在单 APK 中仍无 receiver；DirectHost 直接创建映射，v22 已验证 App 域 POSIX 写入。SAF 只适合单次导入导出。 |
| 后台进程/生命周期 | Android 前台服务/进程 | 采用 | 与 PRoot 无关；单 APK 继续用 Termux 进程模型。 |

## 已收到决定

1. **工具链**：git、python、ripgrep、jq、tmux 全部预装。v22 首次安装已实测版本和存在性检查。
2. **沙箱**：v65 已用 `abwrap-android` 3.0.4 接入官方 `dsh-sandbox-local` 的 `runnerCommand`，实测 workspace-write 与子代理写入通过、工作区外写入被拒；包安装等越权操作仍走 danger-full-access 审批，不另做路径白名单沙箱。
3. **存储**：优先走正常授权后的 Termux storage 路径（自定义授权+symlink），SAF 只做导入导出。v26 已补齐权限页 native bridge 并验证开关、系统授权和 App 域写入。
4. **终端**：采用给 Standard preset 挂载 persistent-shell 的方案；另补 subprocess-local 的 Android 平台检查。v22 已通过。
5. **包安装**：v30 已在 bash 工具内实现独立的一次性审批；临时 Key 实测 `pkg install -y cowsay` 审批、安装和跨 provision 持久化均通过，会话保持 Workspace write。
6. **模型与渠道**：v31 已完成切换、思考深度、last-choice 默认和自定义 OpenAI 兼容渠道的 UI 与真实回合验收；遵循官方 DSH 仅保留 last-choice，Geek 已删除固定默认 UI。
7. **包管理器与插件**：v33 在 install.bash 中预装 pnpm 10.26.2（Termux env shebang，失败不阻塞基础引擎），bash 审批覆盖 npm/pnpm/yarn/npx；实测 npm 和 pnpm 安装均出现 Node 包审批卡并成功，插件市场安装/启停/卸载通过。插件更新、`.tgz` 导入和 Cordis 动态面板仍待验收。
8. **官方优先**：以官方 DSH 为上游，先保证官方 DSH 插件和官方功能；社区 `Made for DSH Go` 适配暂缓。v34 发现市场插件 `dsh-media` 与当时引擎 rc.5 的版本声明不匹配，未强制安装；v65 市场显示 `dsh-media` 0.3.3（官方，可安装），尚未在 test1 安装验收。官方 DSH Web 已在 WebView 内完成同会话真实回合。

## 方案建议（回答沙箱、存储、libc、Web）

- **沙箱性能/管理**：v65 已用 `abwrap` 作为官方 `dsh-sandbox-local` 的 `runnerCommand`，以用户态 workspace-write 满足工作区边界，越权操作仍 fail-closed 并逐次 danger-full-access 审批；不另做路径白名单沙箱，避免 Android 上 bwrap/Landlock 不可用及误伤成本。
- **共享存储**：v26 已按“正常授权 + DirectHost 建映射”实现并验证 App 域 POSIX 写入；权限页开关通过 native bridge 弹出系统授权框，不再返回 `MissingPluginException`。`termux-setup-storage` 的 receiver 仍不存在，但不影响 App 自有 `~/storage` 映射。SAF 仍只用于单次导入/导出。
- **libc**：Termux 本身就用 Bionic，当前方案已经是性能最佳；PRoot Ubuntu 是 glibc 兼容层，只应用于 Termux 没有的 glibc-only 二进制，不应作为默认运行时。OpenCode for Termux 使用的是 `glibc-repo`/`glibc` 兼容层而不是 PRoot，可作为 glibc-only 二进制的优先参考。
- **Web 模式**：官方 DSH Web 是引擎自带的网页界面。移动端本地对话不需要它，但“手机作为常开 DSH 主机、从 PC/平板浏览器访问”、宽屏/平板布局、官方 UI/插件面板对照是有效场景；前端已有 WebView/“Open in DSH Web”承载。当前空白/Preview 是缺陷，不是取消该功能的理由，优先级可低于终端和工具链。

## 仍需你决定

1. **glibc-only 二进制**：接受“优先 Termux glibc 兼容层（OpenCode 方式），不默认 PRoot”，还是完全不做？
2. **Web 模式**：本地移动端可以暂缓；是否把“手机作为 DSH 主机、PC 浏览器远程访问”作为下一轮场景？

## 下一轮顺序

1. 工作区文件编辑/预览和配置分享（v38 已用 Termux OpenSSH 打开官方 DSH Web；v40 已把 Termux 会话做成独立分区、单 PTY 和结束即清理，v41 再改为 AI 归档后删除、Termux 直接删除，v42 给本机 dsh-termux 补上删除接缝；v37 分享与 v36 SSH 历史、v33 日志导出、v34 Web 本地模式已验）。DSH Remote 和 Remote 页备份入口已从 Geek 版移除。
2. 工作区分组/移除、文件编辑/预览、自动制品下载的网络回退（文件下载已在 v35 修复）。
3. 官方插件兼容性：在 test1 从官方市场安装 `dsh-media` 0.3.3，验证通用插件配置表单、官方工具卡/图片/视频预览与任务；不默认绕过版本检查。
4. 插件/Cordis 收尾：更新、导入 `.tgz`、动态面板和插件重启后行为；社区 `Made for DSH Go` 插件暂缓。
5. 视需要再处理 Agent Team 实验能力、技能热加载和自动化历史刷新。


v52 只改 Geek 前端/发布链：应用名、官方 DSH harness 图标、本仓库 Release 自动更新；后端仍是原生 Termux 内的 DSH，没有 PRoot 或虚拟层。


v53 只改 Geek 前端品牌与关于页：应用内和桌面图标统一为官方 DeepSeek Harness 鲸鱼，关于页删除 DSH Go 作者/个人主页并链接本仓库；后端仍是原生 Termux 内的 DSH，没有 PRoot 或虚拟层。


v53 给验收表增加 ⊗ 状态，表示 Geek 主动收口/删除；当前核心表只有手机控制/Android shell 一项为 ⊗，其余 ✗ 仍是未接通或缺少本机后端。

v54 把后端从 dsh-termux 0.2.2-rc.5 升级到 0.3.0-rc.2，重建接缝、原地替换旧引擎并去掉 addons 归档；Flutter AOT 未变，仍没有 PRoot 或虚拟层。v55 换用 0.3.0-rc.2-termux.2，修复 JSONL 发布路径缺失 rename import 的上游打包缺陷。

v59 在真机冒烟 0.3 的 schedule 收口（`schedule/create` 优先、active 切换、状态与目标显示），并保留端点缺口说明。v60 收口 schedule 编辑器/列表的错误文案，定位到 `new_once` 立即运行时 SDK server 与 SessionController 的写句柄冲突。v61 在 `@dsh-go/native-rpc` 前置 `schedule/resolve-agent` 监听，先解析 AgentRegistry 中已存在的 live Agent，再走 SDK server 恢复路径；真机验证 立即运行 可送达并写入 deliveryHistory。v62 修复全新安装时 `cordis.patch.yml` 写入前根目录缺失的 `PathNotFoundException`，全新数据目录启动引擎、自动 provision 与 run-now 均通过。v63 在 geek-native profile 增加 127.0.0.1:43177 的 `@deepseek-ai/dsh-host-webserver`，并让 native 引擎就绪地址使用该端口，DeepSeek 账号登录不再卡在“正在启动引擎”，能打开官方授权页。


v64 在 geek-native profile 加入官方 `@deepseek-ai/dsh-web-app`（覆盖 webserver/web-runtime/connection 到固定的 127.0.0.1:43177，关闭 stdout URL 打印和自动开浏览器），并由 native-rpc 从 `webserver/entry-url` 取每次进程的 launch token 写入 `$DSH_HOME/web-token.txt`、由 Android `TermuxEngine` 等待并上报，修复网页版 404/401；同时验证 DeepSeek 账号登录、账号模型回合、Termux 终端、子代理 `subagents/interruptByUser` 与 schedule 启用/停用/立即运行在 v64 下正常。

v65 接入 `dukmu/abwrap-android` 3.0.4（修复无 `--chdir` 时 cwd 变为 `/` 的补丁）作为官方 `dsh-sandbox-local` 的 `runnerCommand`，APK 内嵌二进制、许可与修改说明并由 `ProvisionRuntime` 解出可执行文件；test1 真机验证工作区写入、工作区外写入被拒、以及子代理 bash 工作区写入。同时 Geek 构建按收口清单用 `geekBuild` 隐藏/隔离 DSH Go 媒体生成协议 UI 与专用设置页，`dsh-media` 走通用插件配置表单；未改动上游引擎源码。

v65 后源码收口：按官方 DSH 默认模型语义仅保留 last-choice，删除 DSH Go 固定默认 UI、`rememberLastSelection` 字段处理、模式切换与旧引擎提示；设置页模型卡只编辑当前主机的 last-choice 默认，不切换当前对话模型。
