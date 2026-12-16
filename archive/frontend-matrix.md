# DSH-Geek Single v69（官方 DSH 0.3.0-rc.2 为上游/后端基线；前端基于固定社区前端基线；v31-v69 验收）

以 **DSH 官方**（[DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness)，引擎/协议基线为官方 `@deepseek-ai/dsh` 0.3.0-rc.2）为上游和功能判定基准。前端初始源码是固定的社区前端基线（提交见 `export/upstream-revision`）；DSH Geek 是建立在 DSH 之上的旁支，不是上游。DSH Geek 独有功能不算官方能力，Geek 主动收口或删除的项目标 ⊗。对象是 Android ARM64 单 APK，不含 iOS、鸿蒙或旧双应用版的验收结果。这里按可见功能分组，不是逐个设置项的 UI 测试报告。

从 2026-12-10 起验收优先级改为 **DSH 核心功能**（会话、工作区、文件、工具、权限、模型、技能、子代理、自动化、插件、Web/远程）；本表中的前端扩展项（宠物、酒馆、社区、DS Bot、主题、语音、分享等）暂缓。核心清单、PRoot→Termux 对照和待定项见 [dsh-core-matrix.md](dsh-core-matrix.md)。

| 标记 | 判定标准 |
| --- | --- |
| ✓ 前端已验收 | 在同条单 APK 线上走过实际 Flutter 操作，并标注证据轮次（v19/v20/v22/v30-v40）。 |
| △ 后端已验收 | 客体协议或离线夹具通过，不能算 Flutter 操作通过。 |
| ◐ 部分通过 | 同一组里已有子项通过、仍有子项未接；说明里分别写明。 |
| ⊗ 已收口 | Geek 设计主动屏蔽、替换或删除，不再作为待修缺口；与普通 ✗ 区分。 |
| ✗ 当前未接通 | 未主动收口，但代码关闭或本机缺少必要接口。远程主机可能不同。 |
| ? 待验收 | 没有足够证据；界面存在不等于可用，也不等于失败。 |

证据：[v69 旧品牌字段清理](tests/v69-brand-removal.txt) · [v68 DSH Geek 改名](tests/v68-dsh-geek-rename.txt) · [v67 DSH Geek 品牌清理](tests/v67-dsh-geek-cleanup.txt) · [v65 abwrap 沙箱与官方媒体收口](tests/v56-native-rpc-spike.txt) · [v55 dsh-termux 0.3.0-rc.2-termux.2](tests/v55-dsh-030-termux2.txt) · [v54 dsh-termux 0.3.0-rc.2 后端](tests/v54-dsh-030.txt) · [v53 官方 Harness 品牌与 DSH Geek 仓库](tests/v53-official-harness-brand.txt) · [v52 社区名称、官方图标与仓库更新](tests/v52-community-updates.txt) · [v51 清理与输入区元信息](tests/v51-no-custom-backup.txt) · [v48 P2 验收](tests/v48-p2.txt) · [v47 离线核心与首次启动](tests/v47-offline-core.txt) · [v46 原生插件配置表单](tests/v46-native-config-form.txt) · [v45 Cordis 动态插件本机开关](tests/v45-cordis-switch.txt) · [v43 Agent Team、文件编辑与插件更新](tests/v43-agent-team-files-plugins.txt) · [v42 本机 Termux 删除接缝](tests/v42-termux-delete-seam.txt) · [v41 归档后删除与 Termux 直接删除](tests/v41-archive-delete.txt) · [v40 Termux 分区、单 PTY 与结束会话](tests/v40-termux-sections.txt) · [v39 Termux 会话与 AI 会话并列](tests/v39-termux-sessions.txt) · [v38 Termux OpenSSH 远程主机](tests/v38-termux-ssh-host.txt) · [v37 DSH Remote 中继、备份恢复与分享](tests/v37-remote-backup-share-guest.txt) · [v36 官方 SSH 远程主机](tests/v36-ssh-host-guest.txt) · [v35 工作区文件下载与官方会话导出](tests/v35-local-files-guest.txt) · [v34 官方 DSH Web 与官方插件](tests/v34-official-web-guest.txt) · [v33 插件与 npm/pnpm 审批](tests/v33-plugins-pnpm-guest.txt) · [v32 技能、子代理/团队与自动化](tests/v32-skills-subagents-automation-guest.txt) · [v31 模型切换、思考深度与自定义渠道](tests/v31-model-guest.txt) · [v30 存储桥与包审批后端](tests/v30-storage-package-guest.txt) · [v22 终端、预装工具链与共享存储](tests/v22-flutter-guest.txt) · [v19 干净安装、生命周期、真实 DeepSeek 聊天](tests/v19-first-run-guest.txt) · [v20 升级及后端回归](tests/v20-backend-guest.txt) · [v20 Flutter 验收](tests/v20-flutter-guest.txt) · [早期单 APK Termux PTY](README.md#verified-on-the-guest)。v20 保留了 v19 的 Flutter AOT；v20 升级后读回了 v19 会话，2026-12-10 又在独立的全新 v20 客体上重发真实模型请求并完成附件、审批和会话操作验收。v31/v32 复用 v30 AOT；v33 因 install.bash 改动重建，Flutter AOT 不变；v34 复用 v33 APK；v35 只重建 Android 前端以修复 Termux 物理路径下的文件下载，Flutter AOT 仍不变；v36 为 SSH 启动命令修复重建了 Dart AOT；v37 仅调整 SSH 主机的对话备份页并重建 Dart AOT；v38 重写 Geek Remote 页并重建 Dart AOT；v39 加入 Termux 会话与 AI 会话并列；v40 改为 Termux/AI 两个可收缩分区、一会话一 PTY，并让 exit/结束会话停止 PTY 后移除左栏行；v41 让 AI 活动列表只保留归档、永久删除只在归档页出现，并把 Termux 改为长按直接删除会话；v42 给本机 dsh-termux 补上删除接缝，Termux 删除会真正移除并 tombstone Host 记录，AI 归档页的永久删除也随之启用。v31 完成模型/渠道，v32 完成技能、普通子代理和自动化，v33 完成 pnpm 预装、插件页安装/启停/卸载和 npm/pnpm 审批，v34 打开官方 DSH Web 并在同一会话完成真实回合，v35 修复工作区文件保存到「下载」并核对官方会话日志导出；v36 在真实 Armbian/RK3588 主机上完成官方 SSH 主机连接、远程 DSH 启动、隧道和真实模型回合，并修复带环境赋值的自定义启动命令；v37 在自建 DSH Remote 服务上完成 LAN 与强制 Relay 连接、真实 `RELAY-37` 回合、SSH 远程 Web、会话备份/恢复和加密分享链接/`.dshgeek` 回放/继续聊。v38 把 Geek 的 Remote 页替换为 Termux OpenSSH 主机启动器：只列已保存主机，点击后用 Termux 自己的 ssh 建本地转发并打开官方 DSH Web；DSH Remote 和 Remote 页内的备份入口不再提供，v37 的 Relay/备份记录仅作历史。以下 `✗` 指**当前单 APK 本机**，不是对官方 DSH 或任意远程主机的判定。

共 56 组：**26 组 ✓、3 组 △、5 组 ◐、8 组 ⊗（Geek 主动收口）、4 组 ✗、10 组 ?**。按功能组计数，不代表代码覆盖率；⊗ 不计入待修缺口。v22 把会话终端和手机存储映射从缺口改为通过/后端通过；v30 补齐权限页存储开关并加入独立包安装审批门；v31 把模型切换、思考深度、last-choice 默认和自定义渠道从 △ 改为 ✓；v32 把技能与自动化改为 ✓，子代理/团队组因 Agent Team 面板为空改为 ◐；v33 把插件市场安装/启停/卸载改为 ◐；v34 把官方 DSH Web/同会话网页布局从 ? 改为 ✓；v35 把工作区文件保存到「下载」改为通过，编辑与 PDF/媒体预览仍待验（◐）；v36 把官方 SSH 主机管理/启动/连接/切换改为 ✓，并修复带 `NAME=value` 的自定义启动命令；v37 把加密分享卡/链接/HTML/Markdown/`.dshgeek` 导出组改为 ✓，把 DSH Remote 组和“回放/继续聊/ZIP/备份恢复/配置分享”组改为 ◐（自建 Relay 的 LAN/Relay 与备份恢复通过，官方托管 Remote Web、配置分享等仍未验）；v38 把 DSH Remote 组改为 ✗（Geek 版已移除），SSH 组改为 Termux OpenSSH 启动器并重新验收；v39 在“Flutter 会话终端”组补上新建会话分流、左侧队列并列和切换/重启恢复；v40 补上两个可收缩分区、单 PTY、exit/结束清理；v41 改为 AI 两段删除和 Termux 直接删除；v42 把删除接缝装进本机 dsh-termux，Termux 与 AI 归档页都可真删；v43 增加内置 Agent Team 开关、文件新建/编辑与 Termux 路径预览回退，并把插件更新改为原子 `updateBundle`、修正 Termux `.tgz` 导入路径，Termux 行也可置顶/移入文件夹；v44 在插件页顶部加 Cordis DSH Web 外链和默认关闭的插件原生界面总开关，去掉 All Features 的原生 Cordis 页，并恢复受限桥的 `native-ui/native-stream`（需重新 provision 才生效）；v45 再加本机 Cordis 动态插件总开关，默认关闭时通过 app 自有 `--patch` 覆盖层禁用 host/client runner、Web 面板和 preset inspect 工具，开启/关闭都会重启本机引擎，远端 SSH/relay 仍由远端 DSH Web 自己管理。v46 修复单 APK 的 `config-source.js` 缺失与 `dsh-config-editor` 异步写契约，v45 原地升级后本机插件的详情页出现「设置」，schema 表单可读写；插件配置页的 wire 后端与远端主机仍复用原路径。v48 完成 P2：命令/引用、排队/插话/中断、版本与编辑重发、草稿/引用、Markdown/表格/工具卡/轨迹、PNG/PDF/WAV/MP4 预览、工作区分组/移除、分享链接外部接收与删除、SSH 私钥/主机密钥变更/断网手动恢复、自动启动/后台通知/OEM 指引、`workspace/launch.env` 启动环境，以及真机 root/ADBKeyboard 手机控制。真机无线配对与真机 Shizuku 未重复，列为后续。v51 在 Geek 构建中删除设置里的 AI 权限、手机操控、宠物入口和 3D 鲸屿卡片，把模型与当前工作权限移到所有会话（含新对话）输入下方，并从 APK 去掉宠物/鲸屿资产；同时移除 DSH Geek 的远程会话备份页/搜索项和 Geek 的「分享配置」入口，备份留给官方 DSH 插件渠道；test1 原地升级后两个胶囊均可打开原面板，新对话同样可改权限，＋ 仅保留计划模式，会话详情不再重复模型/权限，Geek 清单不再声明手机无障碍/宠物悬浮服务和 SYSTEM_ALERT_WINDOW，自动更新检查默认关闭且开关隐藏。

## 首启、宿主与终端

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

## 对话、会话、模型与权限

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

## 工作区、文件与扩展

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

## 手机、连接与独立功能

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

v20 Flutter 已完成文件/图片选择到发送、审批点击到磁盘效果、回合停止和会话改名/归档/恢复/分叉/置顶验收；v22 已补齐会话终端、预装工具链和共享存储映射；v30 已补齐权限页存储开关，并给系统包安装加上独立审批门（前端仍复用现有审批卡，显示包安装专用原因）；临时 Key 实测 `pkg install -y cowsay` 审批、安装与跨 provision 持久化均通过。v31 复用 v30 AOT，完成模型切换、思考深度、last-choice 默认和自定义 OpenAI 兼容渠道的真实回合验收；v32 完成技能调用、普通子代理谱系和自动化的新建/运行/历史/编辑，Agent Team 面板仍为空。下一轮以 [DSH 核心清单](dsh-core-matrix.md) 为准：v33 已完成 pnpm/插件页和 npm/pnpm 审批，v34 已打开官方 DSH Web 并完成同会话回合；v35 修复文件下载，v36 完成官方 SSH 主机，v37 完成自建 DSH Remote 的 LAN/Relay、SSH 远程 Web、备份/恢复与加密分享；v38 用 Termux OpenSSH 取代 Geek 的 Remote 页，移除 DSH Remote 与备份入口；v39 把 Termux 会话作为左侧队列中的一等会话；v40 改为 Termux/AI 两个可收缩分区、一会话一 PTY，exit/结束即关闭并移除；后续做工作区文件编辑/预览和配置分享（如恢复）；社区 `Made for DSH Geek` 插件暂缓。主线代码不代表生产发布；客体签名、APK 和第三方二进制都不入库。除此之外，v20 后端改动的重点是修复 Android 图片存储，并非恢复所有 Go 扩展。


v52 将应用名改为 DSH Geek，启动图标改为官方 DSH harness 鲸鱼图标；Geek 构建的应用内更新改用本仓库 GitHub Release（`update.json` 和自动检查已恢复），后端继续原生运行在 Termux，不使用 PRoot/虚拟机/虚拟层。


v53 只调整 Geek 品牌与设置文案：设置底部和应用内品牌标记统一为官方 DeepSeek Harness 鲸鱼，桌面四个图标改为官方标志的浅色/夜幕/霜白/墨版本，关于页删除 DSH Geek 作者与个人主页信息并链接到 `1069982559/DSH-Geek`；DSH 引擎、Termux 后端和离线 UI 未变。


v53 同时校准验收表：永久删除会话按 v42 收据改为 ✓；主题/图标组因 v53 官方图标验收改为 ◐；原本表示为缺口、但已由 Geek 主动屏蔽或删除的项目改用 ⊗，共 8 组。


v65 按收口决策把媒体相关入口限定为官方机制：Geek 构建隐藏生成模式、媒体卡/操作、专用图像与视频设置页与相关协议特判，`dsh-media` 插件改走通用插件配置表单，工作区媒体按官方工具/文件预览呈现；沙箱改用 abwrap runner 后工作区写与子代理写通过。

v65 后源码收口：按 DSH 官方默认模型语义仅保留 last-choice（切换模型或思考深度后由主机记住最后选择，供下次新建对话使用），删除 DSH Geek 的固定默认 UI、`rememberLastSelection` 字段处理、模式切换和相关旧引擎提示；设置页模型卡只编辑该 last-choice 默认，不切换当前对话模型。


v67 清除 Geek 构建中残留的 DSH Geek 品牌：l10n 提示词与使用帮助改为 DSH Geek，用户手册/支持技能同步更新，启动与首启摘除酒馆/伙伴入口，社区与论坛导向官方 DeepSeek Harness 社区，诊断包与下载目录改为 DSH-Geek，分享回放页与已保存草稿同步迁移。


v68 将 Geek 自有的 `dsh-geek` 标识统一改名为 `dsh-geek`（协议路径/字段、桥接包、`@dsh-geek/native-rpc`、profile 与数据目录），官方 `@deepseek-ai/*` 与 `dsh-goal*` 保持不变；同时修复 v68 首次升级时旧 `.local/share/dsh-geek` 因新目录已预建而跳过迁移的问题，合并旧数据且保留新 `cordis.patch.yml`，并重建 RK AOT 与单 APK。


v69 移除项目内剩余的旧品牌字段：协议清单/服务 `dshGeek`、环境变量 `DSH_GEEK_*`、深链 `dshgeek://` 与 `.dshgeek` 分享文件、MIME、Dart/Kotlin 标识与文件名、原生桥接与本地/鸿蒙符号、指南链接、回放页、分享服务、市场/示例清单、本地化 ARB 与原生资源；官方 `@deepseek-ai/*` 与 `dsh-goal*` 保持不变。
