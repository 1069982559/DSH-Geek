# DSH Geek 官方 Cordis 插件兼容与原生渲染实施规范

**交付目标：同一个符合官方 DSH 规范的插件包，不修改源码、不二次打包，能在官方 DSH 与 Geek 安装。Geek 在已验证的插槽用 Flutter 绘制并回传交互；不支持的界面明确转到官方 Web。** 插件作者只维护一个官方工程。适配工作由 Geek 承担。

基线：Android 单 APK `0.1.7+77`，`dsh-termux 0.3.0-rc.4-termux.1`，官方 [DSH `dsh-v0.3.0-rc.4`](https://github.com/deepseek-ai/deepseek-harness/tree/22a53e17f6b4c38096bfa655da76c46f2f9887b3)。本文替代原先以动态运行卡片为第一目标的计划。`single-apk/`、`export/` 相对本仓库；`app/`、`packages/` 相对 [按固定基线导出的前端](../BUILDING.md)。

**当前进度：** rc.4 引擎、插槽目录和动态渲染骨架已接入。P0-1 的 profile 持久化修复、主机侧测试和 test1 回归已完成（§2.1、§4.4）；P0-2 的固定 A/B/C 样本、rc.4 `pluginManager/*` 回执核对及官方 Web/Geek 安装、启停、重启、卸载对照也已完成（§2.2、§4.4）。P0-3 的标准 Client 加载器已接通：官方启动图条目校验、`/plugins` 原始 Bundle 经认证载体抵达、官方 `ClientModuleSystem` 依赖物化、入口 `apply` 激活、四个官方插槽注册、缺依赖定位、卸载和切连接后旧响应丢弃均由 Node/Dart 单测覆盖（§4.4）。P0-4 的原生插槽绘制与交互已接通并完成首轮设备复验：候选 APK `67aac4cd…`（GEEK `28e8b776…`）在 test1 的设置→大肥鱼页原生显示 React 控件，`停用`/`启用` 经 `fetchRequest/fetchResult` 与官方状态更新生效并可返回再次挂载；Node/Dart/Flutter 测试覆盖 `slotMount/slotOps/slotEvent/slotRelease`、`fetch` 来源/方法/路径限制与代次过滤（§3.3、§4.4）。P1-1 已把 QuickJS 移入 Android `isolatedProcess` 服务（`CordisIsolatedService`），脚本和 JSON 消息经两条管道传输；test1 杀掉 worker 后聊天进程存活、标准页面自动恢复，旧 epoch 回调被丢弃（§3.5、§4.4）。P1-2 已补输入法合成事件、焦点/失焦值、键盘类型与 `optgroup`/禁用 `option` 处理及单测；样本 C 的显式回退与原因提示也已实现并在 test1 验证：C 因 `pending: waiting for injected services or parent slots` 无法激活时，设置页显示“界面没能加载/网页版”，回退页展示原因并可打开官方 Web（候选 APK `4db33af7…`，GEEK `d0718453…`；§4.4）。按包失败隔离已实现并完成设备验证：B 与 C 同开时 Host 保留已激活的 B，只将 C 作为 pending 条目提供回退入口，B 的原生页面仍可打开并正常重载（APK `0c7f4598…`，GEEK `835f2c13…`；§3.3、§4.4）。模块样式资源已实现并完成设备验证：标准 Client Host 通过 `meta().stylesheets` 安装正式样式，支持包内多表、依赖顺序、冲突去重、asset 解析与卸载清理，设置页探针的样式与原生页面均已确认生效（APK `3fc1e69a…`，GEEK `a33fea9b…`；§3.3、§4.4）；`isolation.style` 的原生 CSS 作用域尚未实现，显式记录并跳过该包样式。另修复标准 Client 重载后的代次错配：`clientState/slotOps/slotError` 统一携带 runtime 的 `standardGeneration`，在 test1 开启再关闭 C 后进入设置→大肥鱼页可正常显示原生内容（APK `2515e60d…`，GEEK `6433ac1a…`；§3.3、§4.4）。双会话隔离与版本切换已接通：标准/动态渲染都按 `sessionId` 绑定独立 React scope，Dart 将 `sessionId` 随 `slotMount` 透传，并在 Host 启动图 `rev` 变化时重新加载标准 Client；Node/Dart/Flutter 覆盖 S1/S2 会话隔离与切换、重绑重建和版本切换后的清理（§3.3、§4.4；设备 UI 专项待补）。P1-1 已完成资源超限与权限拒绝设备验证：3 秒死循环由 QuickJS 中断并由宿主侧发布超时 `slotError`，64MB 堆分配上限报 `out of memory`，越权 `fetch` 被拒绝；两种错误均可通过页面“重试”恢复，app 进程与标准 Client 宿主保持存活，临时探针已卸载（最终 APK `4c213752…`，GEEK `86c98ba8…`；§3.5、§4.4）。P1-2 无障碍/焦点/配置更新已补齐并完成设备验证：原生渲染输出 `aria-label`/`role`/`aria-live`/`aria-hidden` 语义（按钮/标题/输入框/复选框/下拉可读、隐藏子树不进语义、焦点输入与切换下拉失焦、点击/勾选/下拉状态更新）；启动图 rev 切换时条目 `config` 随新图传给 `apply`；重复释放/重挂载的 effect cleanup 计数不泄漏（最终 APK `e4e0b464…`，GEEK `1390479a…`；§3.3、§4.4）。P1-2 真实双会话/版本切换 UI 设备专项已补齐：聊天页按会话挂载 `conversation.composer.dock` 与 `conversation.hero.options`，切换两个真实会话时 `surface` 与 `sessionId` 隔离、卸载 cleanup 递增；探针 0.1.0→0.1.1 升级后在重启引擎刷新启动图时显示 V2 样式并保持交互（最终 APK `f88548a2…`，GEEK `27e6310e…`；§3.3、§4.4）。同时修复真实 B 激活时聊天页的渲染异常（`clipBehavior` 无 decoration 断言导致灰屏 ErrorWidget）、整宽按钮与 flex 行内文字不收缩问题，以及插槽卸载时 `releaseStandardSurface` 触发 setState 的崩溃。**P1-2 验收清单已勾选；后续先补 `cordis_run` 或按需处理 Host 版本升级不重启引擎时不刷新启动图的热切换限制**。§3 是实现约束，§4 是验收清单和交接记录。

## 1. 兼容契约与基线

### 1.1 不另建插件标准

| 范围 | 必须遵循 | 不接受的实现 |
| --- | --- | --- |
| 开发与分发 | 使用官方包清单、Bundle patch、标准构建产物及依赖；已发布包直接使用 | Geek SDK、第二个入口、额外 manifest、私有包格式、要求作者提交 Flutter 或 JSON 界面 |
| 安装与管理 | 用官方 [Plugin Manager](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/boot/plugin-manager/README.zh.md) 管理 profile，沿用其权限、版本和平台检查 | 另建安装数据库作为事实来源，靠修改设备 `node_modules`、市场上架或 `adapted` 标记获得原生能力 |
| 客户端 | 遵循 [Client Modules](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/modules/README.zh.md)、Cordis 注入、官方服务、React 和插槽语义 | 要求 `dshGo`、`dshGeek`、专用插槽或 API；按包名硬编码界面；把安装包拆成动态代码重新注册 |
| Geek 内部 | 可实现模块传输、受限 IPC、React 宿主、`HostOp`、Flutter 布局、能力判断与诊断 | 插件必须生成或解析这些内部消息，或必须调用 Geek 私有桥才能运行 |

现有 `dsh-geek.panel`、`DshUiPanelAdapter`、市场标记及 Web 占用探针不作为新路线的依赖，也不计入标准 Bundle 原生覆盖。保留已有用户功能，不在本次适配中强制迁移。**判断方法：去掉 Geek 客户端后，同一安装包仍能在干净的官方同版本环境按原方式使用。**

### 1.2 两条加载路径分别验收

| 路径 | 来源与生命周期 | 渲染依据 |
| --- | --- | --- |
| **主线：标准安装型** | Plugin Manager 安装并选入 profile；Host 按 Loader 配置激活；跨重启保留安装选择 | 有界面时按官方 `dsh.client`、`./client` 导出和启动图加载，在插件实际注册的插槽显示；纯 Host 插件不创建界面 |
| **保留：动态定义** | [Host Runner](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-host-runner/README.zh.md) 管理会话内的版本与运行实例，进程重启后定义消失 | 官方动态 Client Runner 的 `getClientCode`、`key: 'self'`、`host.call` 和审批流程，详见 §3.6 |

rc.4 的 [工具包](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/tool-cordis/README.zh.md) 提供只读 `cordis_inspect`；安装可用官方 `plugin_manager` 或管理页。主线不依赖新增模型工具、解析模型 Markdown 执行代码或伪造历史调用。安装型插件无须拥有动态 `pluginRunId`，也不能假设它拥有动态求值器注入的 `harness`、`styles` 或 `host`。

### 1.3 升级时保留的回归基线

Geek `v0.1.6` 用 rc.2 引擎配旧 [前端插槽目录](https://github.com/ccch1mneyyy/dsh-Go/blob/e8152835587945187132c871dc98ba1af8227a06/app/lib/plugins/seams/slot_catalog.dart#L1-L16)。当前 `app/lib/plugins/seams/slot_catalog.dart` 已标为 rc.4。今后升级须同时核对运行时版本、客户端模块图、插槽目录和测试夹具，不能只改版本字符串。

| 基线 | 官方插槽数 | 类型 |
| --- | ---: | --- |
| Geek 0.1.6 前端目录 `0.2.2-rc.1` | 109 | `single`、`list`、`keyed`、`chain` |
| [官方 `0.3.0-rc.2` 目录](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.2/packages/extensions/cordis-client-runner/src/client/slot-catalog.ts) | 151 | 新增 `hoc` 类型 |
| [官方 `0.3.0-rc.4` 目录](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/slot-catalog.ts) | 152 | `single` 53、`list` 60、`keyed` 31、`chain` 5、`hoc` 3 |

数字只统计官方目录唯一键，不含 Geek 自有展示位置。逐键比较 rc.2 与 rc.4，新增的是 `app-cast.overlay`，没有删除键。它由 `shell.overlay` 中的 `app-cast` 条目声明，并非始终可用。**目录有 152 个键，不等于运行时挂载了 152 个插槽，更不等于支持了 152 种原生界面。**

目录按键比对 `kind`、`scope`、`declaredBy`、`replaceRisk`；接入时另查 `ownerProps`、`slotInject`、`hookContext`。官方元数据与 Geek 的展示策略分开，未知位置不得默认替换原生界面。

### 1.4 动态交互区的身份规则（仅用于动态路径）

rc.4 [运行时](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/runtime.ts#L155-L158) 使用 `dyn/{pluginId}` 作为动态模块名。[注册守卫](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/guard.ts#L119-L124) 把 `tool.view.cordis` 的 `key: 'self'` 改写为 `{pluginId}.{packageId}`。

以 `pluginId = p1`、`packageId = v2` 为例：

| 字段 | 正确值 | 用途 |
| --- | --- | --- |
| `slot` | `tool.view.cordis` | 运行卡片中的业务交互区 |
| `occupant.package` | `dyn/p1` | 模块所有者 |
| `occupant.cell` | `p1.v2` | 插件与包版本的复合键 |
| `pluginRunId` | 当前运行实例 ID | 验证回调目标，不属于 `cell` |

Geek 的[旧匹配逻辑](https://github.com/ccch1mneyyy/dsh-Go/blob/e8152835587945187132c871dc98ba1af8227a06/app/lib/plugins/seams/adapters/cordis_adapter.dart#L39-L44)只把 `package` 或 `cell` 与裸 ID 比较。如果桥接原样报告上表的值，列表能看到 `p1`，详情却可能找不到交互区。当前未采集发布版设备的实际占用记录，不能据此断言所有缺失界面都由它引起。

动态路径回归检查：

1. 在已启用动态 Cordis 的测试主机上运行一个注册 `key: 'self'` 的官方插件。核对官方 Web 卡片、宿主 `inventory`、浏览器上报的占用记录及 Flutter 的 `SeatRequest`。只记录脱敏标识，不保存插件源码、凭据或会话内容。
2. 在 `app/lib/plugins/seams/adapters/cordis_adapter.dart` 中，对动态格式同时校验模块所有者和复合键。用已知 ID 构造完整字符串比较，不按 `.` 拆分；不允许不一致的动态记录退回裸 ID 匹配。仅对确认仍使用裸 ID 的旧来源保留旧规则。可参考 [DSH Go 的匹配修复](https://github.com/ccch1mneyyy/dsh-Go/blob/82dd2e670ec953761d0c56f212c74d601ac08cba/app/lib/plugins/seams/adapters/cordis_adapter.dart#L39-L46)。
3. 区分“属于这个插件”和“此刻允许交互”。前者可识别历史包；后者还必须确认主机、会话、活动包与 `pluginRunId`，并遵守[官方运行卡片的替代规则](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/ui-cordis/src/client/CordisRunRow.tsx#L53-L127)。旧卡片不能调用新实例。
4. 覆盖正确组合、错误所有者、错误包、含点 ID、同包重跑、两个会话、卸载后迟到事件。若占用表里根本没有该条目，先查客户端是否已加载、父插槽是否存在、桥接是否上报；改匹配器不能解决这些情况。

## 2. 工作拆分与实施顺序

按编号推进，每项完成后在 §4 留下证据再勾选。P0 先在隔离测试环境用审过源码的样本打通一个真实入口；**不把 P0 的进程内试验当作向用户开放第三方代码执行的依据**。P1-1 可与 P0 并行，是开放第三方原生执行的前置条件。

| 任务 | 工作内容与主要改动位置 | 完成条件 |
| --- | --- | --- |
| P0-1 | 复现并修复 profile 覆盖；`single-apk/ProvisionRuntime.kt`、`single-apk/native-rpc/profile/`、`single-apk/tests/` | 首装、重启、覆盖升级和失败恢复均保留用户变更，内置组件仍可更新（§2.1） |
| P0-2 | 官方安装与 Web 对照；`packages/dsh_client/lib/src/plugins_api.dart`、`app/lib/ui/plugins/` | 同一包在官方 Web 和 Geek 使用官方管理流程完成安装、启停、重启、卸载；能区分安装、选择和实际激活（§2.2） |
| P0-3 | 接通官方启动图与模块加载；`packages/dsh_client/lib/src/client_inventory_api.dart`、`app/cordis_native/src/runtime.ts` | 无隐藏 WebView，原始 Client Bundle 完成依赖解析、`apply`、注册和卸载；缺依赖能定位到具体模块（§3.2） |
| P0-4 | 在首个官方插槽挂载插件的 React 控件；`app/lib/plugins/seams/`、`app/lib/ui/plugins/seats/`、`app/lib/plugins/native/cordis/` | 未修改的第三方包在原位原生绘制，交互、服务调用、卸载与 Web 对照一致；不能只展示自动生成的 Schema 表单 |
| P1-1 | JS 独立进程、受限通信与故障恢复；`app/cordis_native/native/`、Android 运行时、`cordis_native_platform.dart` | 超限、退出、权限拒绝均不影响聊天或其他会话；未通过时不开放不受信任包的原生执行（§3.5） |
| P1-2 | 补齐首批插件需要的服务、配置同步、资源、样式与输入；`app/cordis_native/src/`、`cordis_native_renderer.dart` | 通过中文输入、异步错误、资源失效、双会话和版本切换测试；未实现的能力明确回退 |
| P1-3 | 标准工程调试、安装与升级；复用官方构建工具和 Plugin Manager | 已验收的原包经独立安装确认进入正式 profile，不修改插件；失败可恢复旧版本（§2.3） |
| P2 | 按真实插件需求扩大插槽与组件覆盖，评估性能，并回归已有动态卡片 | 每新增一处有同包对照、生命周期、权限、回退及性能记录；未通过不扩大范围 |

### 2.1 P0-1：先证明重启不会丢插件

**现状：已修复。** 本轮修复、自动化用例与 test1 回归证据见 §4.4；保留本节作为后续迁移的约束。

**已观察到的风险：** [ProvisionRuntime.kt](../single-apk/ProvisionRuntime.kt) 的 `prepare()` 调用 `installNativeProfile()`。`put()` 比较内置资产与设备文件，内容不同即原子替换，范围包括 `profiles/geek-native/package.json` 和 `cordis.patch.yml`。test1 曾观察到手动追加的测试行在重启后消失。尚不能据此判定所有第三方插件消失都由此引起，须用官方安装操作复现。

1. **先写失败用例。** 在隔离测试实例中使用启动器实际管理的 `geek-native`，不要换成不会经过 `installNativeProfile()` 的其他 profile。按 §2.2 选样本 A，经 Plugin Manager 安装，修改一次插件开关或非敏感配置。记录 `package.json` 的 `dependencies`、有序 `dsh.profile.bundles`、用户 patch、锁文件以及 `listBundles` 与实际加载结果。分别重启引擎、重开 App、覆盖升级 APK，再比较这些事实；不能只查 `node_modules` 是否存在。
2. **区分文件归属。** 首次初始化用 APK 模板；正常启动不按模板哈希覆盖用户可写文件。`@dsh-geek/native-rpc` 等 APK 自有运行组件继续校验、修复。对已有 profile，识别旧模板与用户变更，仅迁移明确属于内置组件的必要项；保留依赖、禁用项、选择顺序、用户配置与未知字段，不静默重新启用插件。
3. **验证迁移和恢复。** 在引擎启动前完成迁移，避免与管理器并发写入。先备份，校验新配置后原子替换；冲突、损坏或写入中断时保留原数据、报告原因并能恢复，不用空模板重置。连续启动两次不重复插入或改写用户内容。
4. **补自动化与设备回归。** 在 `single-apk/tests/` 增加覆盖实际 profile 初始化和迁移逻辑的用例。现有 `provision-smoke.bash` 只覆盖安装器控制流，不能证明 Kotlin 写入策略正确。再验证停用后重启仍停用、卸载后重启不复活、内置 RPC 可连接。

### 2.2 P0-2：固定同包对照样本

| 样本 | 选择标准 | 排除的误判 |
| --- | --- | --- |
| A：纯 Host | 有可观测的工具或服务行为，无 Client 入口 | 不生成空白页面；界面为空不等于安装失败 |
| B：标准交互包 | 优先选择有明确来源、可审查、注册设置或插件配置插槽的第三方包；含真实 React 状态及可核对的交互结果 | 只列出包名、Schema 表单、WebView 页面或动态探针均不算原生成功 |
| C：超出支持范围的包 | 官方 Web 正常，依赖当前未实现的 DOM、Canvas 或浏览器服务 | 明确展示回退原因，不吞错、不重复执行 |

先在官方同版本环境安装，记录包名、版本、来源、归档 SHA-256、激活条件、注册位置及预期结果。再在 Geek 使用同一份归档验证，不能给两端分别构建。若只有自建官方格式夹具可用，先完成模块测试，**第三方样本验收仍标为待验证**。若官方对照也失败，先排查包、平台和版本，不把失败归给 Flutter。

通过 `pluginManager/*` 核对官方 rc.4 的参数和回执，尤其是 `listBundles`、`installBundle`、启用选择、移除及错误。现有 Dart 文件头的验证基线仍是旧版，不能假设接口完全一致。分别显示**已安装、已选用、Host 激活、Client 加载、实际可交互**；`restart-required` 先提示重启并复查，`failed` 检查已保存的磁盘状态。不得以 pnpm 退出码或 `enabled: true` 作为全部通过的依据。

**固定 A/B/C 同包对照样本（2026-12-19，官方 DSH `0.3.0-rc.4`）：** 官方与 Geek 安装同一个 `.tgz` 归档，不重新打包、不为任一端改源码。`dsh-mole@0.1.10` 的 `engines.dsh: >=0.2.0 <0.3.0` 在 rc.4 实测会被接受（预发布版本参与范围匹配），不能当作不兼容样本。

| 样本 | 包、版本、来源与归档 SHA-256 | 激活条件与声明 | 注册位置与预期结果 | 官方 Web / Geek（test1）实测 |
| --- | --- | --- | --- | --- |
| A（纯 Host） | `dsh-claude-preset@1.0.4`；<https://registry.npmjs.org/dsh-claude-preset/-/dsh-claude-preset-1.0.4.tgz>；SHA-256 `54f1fa5a8a68f436d156ffc8849a1df96169f3e84e3e1a230a425ebb6ee2be81` | `engines.node >=20`，无 `engines.dsh`；可选 peer `@deepseek-ai/dsh-agent-preset >=0.2.0`、`@deepseek-ai/dsh-compaction-basic >=0.2.0`；`dsh.bundle.patch: ./cordis.patch.yml`；无 `dsh.client` | Host patch 在 `preset-claude-code` 行插入 `@deepseek-ai/dsh-agent-preset`（`config.id: claude-code`）；预期 `agentPresets/list` 出现 `claude-code`，新建会话预设菜单可选“Claude Code”，无界面插件加载 | 官方 Web 预设菜单出现“Claude Code”；Geek 的 `include:preset-claude-code` 为 `active`，重启后 `agentPresets/list` 仍含 `claude-code`；无 Client 界面需验证 |
| B（标准交互） | `dsh-persona-dafeiyu@0.9.0`；<https://registry.npmjs.org/dsh-persona-dafeiyu/-/dsh-persona-dafeiyu-0.9.0.tgz>；SHA-256 `64f0d8c5365af0934156a6e79d871bc2da343f2e81067f3be3e4e89d8e89b737` | `engines.dsh >=0.2.0-rc.1 <0.4.0-0`；可选 peer `@deepseek-ai/cordis ^4.0.1`、`@deepseek-ai/dsh-system-prompt ^0.2.0-rc.2 \|\| ^0.3.0-rc.1`、`@deepseek-ai/schemastery ^3.18.4`；Host `lib/index.js` + `dsh.client.platform: web`、`exports['./client']` | Host 插入 `persona-dafeiyu`；Client 声明 `settings.section`、`conversation.composer.dock`、`shell.overlay`、`conversation.hero.options`；预期设置页出现“大肥鱼”，显示当前人设、字数、人设库文件与导入/停用等真实状态控件 | 官方 Web 设置页“大肥鱼”显示当前生效“大肥鱼”、635 字、人设库文件、停用与导入等控件；Geek 仅确认安装、选中、Host `active`，Client 尚未加载 |
| C（超出当前支持范围） | `dsh-xingxi@0.4.9`；<https://registry.npmjs.org/dsh-xingxi/-/dsh-xingxi-0.4.9.tgz>；SHA-256 `b723754f6c958f2eee5527fa63e0bd04175c99799f1c187c51c65dba74f46194` | `engines.node >=22`、`engines.dsh >=0.2.1-rc.2`；Host `index.js` + `dsh.client.platform: web`、`inject: ["slots"]`、`external: ["react"]` | Host 插入 `xingxi`；Client 注册 `sidebar.panellist` 与 `main`（key `xingxi`），绘制星图 Canvas/完整页面；预期官方 Web 打开“星汐”并出现星图与 1 个 `<canvas>`；Geek 当前未实现该 Client/Canvas，需明确回退而非假装成功 | 官方 Web 侧栏“星汐”打开星图，正文有“星图/星册/星历/星坊”、记忆星计数与 1 个 `<canvas>`；Geek 仅确认安装、选中、Host `active`，原生渲染未测 |

- 不兼容验证使用独立固定归档 `dsh-local-history@0.1.5`（<https://registry.npmjs.org/dsh-local-history/-/dsh-local-history-0.1.5.tgz>，SHA-256 `25e29ff0ce8c7525aeba84768ed3aeb6b5613211d82b9bcd56830811f097b2e1`；`engines.dsh: >=0.2.2-rc.1 <0.2.3-0`）：官方与 Geek 的 `installBundle` 都返回 `application: failed`、`error.code: incompatible-version`、`packageResult.kind: unknown`，并在 `packageResult.incompatible` 与 `error.incompatible` 各带同一条未满足要求记录（rc.4 实测为两份重复）；`package.json`/`pnpm-lock.yaml`/`node_modules` 恢复，随后 `listBundles` 不出现该包。
- 其他拒绝回执：重装已安装的同一 A 归档返回 `error.code: already-installed`、`changed: false`；对不存在的 bundle 切换返回 `operation-error` 并带 `diagnostic`；移除 `@deepseek-ai/dsh-base` 返回 `not-removable`；关闭/开启 bundle 与单行 `setPluginEnabled` 返回 `application: applied`、`changed: true`。
- **rc.4 `pluginManager/*` 参数与回执核对：**
  - 从 `typert.remote-client.js` 核对签名：`listBundles(options?)`、`listPlugins()`、`installBundle(spec, options?)`、`inspect(spec, options?)`、`cancelInstall(requestId)`、`waitForInstall(requestId)`、`setBundleEnabled(name, enabled)`、`setPluginEnabled(id, enabled)`、`removeBundle(name)`、`registries()`、`updateBundle(name, version, options?)`、`listVersions(name, options?)`、`readBundleDetail(name, language, options?)`、`listVersionExemptions()`、`setVersionExemption(packageVersion, runtimeVersion, enabled, acceptRisk?)`。Geek 已包装前 11 个；其余 4 个本轮无调用场景，保留后续接线。
  - `listBundles` 在官方 rc.4 接受 Geek 的 `{}`（官方 Web 发送 `{"options":{}}`）；返回项含 `name/official/availability/version/meta/description/enabled/installed/source/optional/removable/readOnlyReason/error/rows/overrides`。第三方归档为 `official:false, availability:profile, installed:true, source:file:<绝对路径>`；未选中的 bundle 仍 `installed:true`，`enabled:false`，`rows` 保留但省略 `entryId`；`listPlugins` 中对应行消失，重新选中后恢复 `enabled:true, fiberPhase:active`。官方可选 bundle 的 `official:true`，而 `@deepseek-ai/dsh-base`/`@deepseek-ai/dsh-web-app` 为 `official:false`；`rows`/`overrides` 形状与现有解析器一致。本次回执未返回 `listedByDefault`，`listPlugins` 的 `diagnostic` 等可选字段未被 Geek 消费，后续按需接线。
  - `installBundle` 成功回执：`stage:"enable", target:<包名>, enabled:true, changed:true, application:"applied", registries:[null], packageResult:{exitCode:0,output,truncated:false,logPath}, bundle, version, warnings:[]`。rc.4 的 HMR 使本轮所有安装/启停/卸载都返回 `applied`，没有出现 `restart-required`；`restart-required` 先提示重启再复查，以及 `failed` 核对磁盘状态，由客户端逻辑和单测保留，设备上以重启后的真实状态验证。
  - `setBundleEnabled`/`setPluginEnabled` 回执：`stage:"enable", target:<bundle 或 include:rowId>, enabled:<bool>, changed:true, application:"applied", warnings:[]`（无 `packageResult`/`registries`）；`setPluginEnabled` 的 `id` 是 `entryId`，关闭 `include:preset-claude-code` 后仅该行在 `listPlugins` 变为 `enabled:false, fiberPhase:null`。
  - `removeBundle` 成功回执：`stage:"remove", target:<name>, changed:true, application:"applied", warnings:[], packageResult:{...}`；卸载 C 后 `listBundles` 中消失，重新安装同一 `.tgz` 再次 `applied`。
  - 模型与测试已更新：`packages/dsh_client/lib/src/plugins_api.dart` 头基线改为 rc.4，补充 `PluginManagerError.platforms`（`unsupported-platform`）与 `PluginPackageRun.unmet`（`expected` 检查）；`plugins_api_test.dart` 新增 5 个 rc.4 回执测试，`dart test test/plugins_api_test.dart` 17 项通过，`dart analyze` 无问题。
  - 状态显示核对：已安装看 `listBundles.installed/availability` 与已安装列表；已选用看 `enabled` 与开关；Host 激活看 `listPlugins` 的 `enabled` + `fiberPhase:active`（不完整时由详情页加载状态/组件清单呈现）；Client 加载以 `cordis-native: clientState active` 与插槽占用日志为准（P0-3 已在 test1 对 B 验证）；原生绘制与实际交互仍由 P0-4 验证，不能用 `enabled:true` 或 pnpm 退出码代替。官方 Web 是 A/B/C 可交互基准；Geek 已在 B 的 `settings.section` 完成原生绘制与交互验证，其余插槽及 P1 能力仍待验证（§4.4）。

### 2.3 P1-3：标准工程从调试到安装

1. 从官方工程开始，按官方要求构建 Host 和可选的 Client 入口；调试版本放在独立测试环境，避免修改正式 profile。单独的 profile 只能隔离配置，不能隔离 Host 代码权限；不可信代码须使用隔离设备或受限环境。
2. 每次修改后重新构建并验证。支持 HMR 时按官方模块图更新；不支持时明确重启调试引擎。记录最后一次通过的包版本和归档摘要，正式安装直接使用该归档，不从聊天记录重建源码。
3. 安装前说明作用范围、Host 权限和依赖脚本，单独取得用户确认；临时预览许可不等于允许永久安装。安装、升级、禁用和卸载复用官方流程，不绕过构建脚本授权和版本检查。
4. 验证正式环境启用与重启。保留上个可用包及配置备份，更新失败时按管理器回执检查已落盘状态，再决定恢复或提示人工处理。安装持久化不包含 React 内存状态；业务数据由插件通过官方可用的存储能力管理。

**不做动态源码自动转包。** 已有动态样本可继续用于渲染回归，但其运行环境与正式插件不同，不把 `inspectPackage()` 的输出直接压缩安装，也不把“安装时保存源码、启动时重新 `define()`”作为正式兼容路径。

## 3. 实现规范

### 3.1 复用什么，替换什么

官方 [SlotRenderer](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-slots/src/client/renderer.ts#L267-L276) 的 `renderRoot()` 仍返回 `ReactNode`。[插槽组合](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-renderer/src/client/scoped-slots.tsx#L1397-L1538) 负责选组件、注入参数和组合子树；[网页挂载](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-renderer/src/client/renderer.ts) 才依赖 React DOM、文档和样式表。只换 `slots.install()` 不会把 React 元素变成 Flutter Widget。

官方 Host 负责包管理、服务、配置与权限。Geek 负责提供与官方一致的客户端加载和插槽环境，并在 React 宿主组件层绘制 Flutter 界面。两条路径共享渲染器，各自按官方规则加载和识别实例。

```text
标准安装包：Plugin Manager → Host Loader → Client Module Registry
                                            ↓
                     WebBootGraph → 原始 Bundle → 客户端模块与服务
                                            ↓
动态定义：Host Runner → Client Runner → 官方 Cordis Context / Slots / React
                                            ↓
                           React Reconciler → 内部 HostOp → Flutter
                                            ↑                 │
                                            └── 事件与输入 ────┘
```

节点差异只是 App 内部的渲染实现，类似渲染器内部的函数调用。它不写入插件包、不发给 DSH Host、不向作者公开；插件不生成这些指令，也不需要知道 Flutter 的存在。

### 3.2 P0-3：从启动图加载正式插件

当前 `client_inventory_api.dart` 能读取部分 `__DSH_BOOT__` 信息；`app/cordis_native/src/runtime.ts` 的 `MiniModuleSystem` 只覆盖简化的 factory、缓存和 React 基座，`start()` 目前为动态视图提供精简的会话绑定及 `tool.view.cordis` 父级。**读到启动图不代表执行了模块；执行模块也不代表挂载了业务组件。**

| 步骤 | 实现要求 | 最小验证 |
| --- | --- | --- |
| 1. 发现 | 对照官方 [manifest](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/modules/src/client/manifest.ts) 补齐当前传输可读的启动图。只解析结构化数据，校验 Host、`release.version`、`release.commit`、图与条目 `rev` | 切换 Host、旧响应迟到、版本变化或图缺失时不复用旧代码；仅有包列表的连接不虚构模块 |
| 2. 取包 | 通过已认证的官方载体取得图指定的 `/plugins` 产物或等价 `fetchBundle()` 响应；遵循组合 URL、分片和资源 revision。凭据只由可信传输层持有 | 同一组合脚本不重复执行；缺失、失效、非授权来源均有明确错误，不执行整页 HTML |
| 3. 加载 | 优先复用官方 [ClientModuleSystem](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/modules/src/client/system.ts)，将依赖浏览器的加载操作留在 Geek 内部适配。按 `inject`、`external`、`immediately`、`provides` 与共享模块表解析依赖 | 区分 factory 登记与首次物化；同一运行域只用一份 React，与 JSX runtime、Hooks 和 reconciler 匹配；依赖缺失不伪造空模块 |
| 4. 激活 | 对照 [ClientEntries](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/modules/src/client/entries.ts) 建立 Loader 条目、服务和同步配置。按官方入口执行 `apply(ctx, config)`，保留作用域、订阅与清理语义 | 验证一个真正注册插槽的包；同时验证依赖撤回、配置变更、销毁后重启。只消费 Host 投影的可同步值，不下发 secret |
| 5. 显示 | 从实际 Slot Registry 获取占用，按 §3.4 提供父级、上下文和交互。服务调用走官方客户端服务和当前连接的权限检查 | 在不启动 WebView 探针的情况下完成注册、首帧、一次点击、一次预期结果；不拿动态 `invoke` 代替正式包的服务 |
| 6. 更新与回收 | 对账启停、卸载、HMR、重连和主机切换；按模块所有权与依赖关系释放旧 factory、样式、资源、React 根、定时器、回调和订阅 | 旧版本下载、事件或异步结果不进入新实例；共享依赖仍有消费者时不误卸载 |

以样本 B 为例，先从已激活的 Loader 条目定位实际提供 Client 的包，不能假定它与顶层 Bundle 同名。核对原包 `package.json` 中的 `dsh.client`（rc.4 浏览器侧为 `platform: 'web'`）与 `exports['./client']` 所指的构建产物。保留原声明，不要求新增 Android 平台标记。使用官方 `__ModuleLoader__` 的 factory 注册约定；Host 明确不支持当前平台时尊重拒绝，不通过改写 manifest 强制启用。

首个样本先覆盖其真实依赖，不要求一次复刻完整 Web 外壳。对 `require.async()`、`require.asset()`、模块样式元数据及同步配置逐项补测试；依赖未实现时按 §3.5 回退。不要通过改写插件 bundle、替换导出或给插件加 Geek 分支绕过失败。

### 3.3 P0-4 / P1-2：原生渲染与事件

`app/cordis_native/src/renderer.ts` 负责 React 宿主提交，`styles.ts` 处理样式，`app/lib/plugins/native/cordis/` 下的 `cordis_native_protocol.dart`、`cordis_native_engine.dart`、`cordis_native_renderer.dart` 分别处理树、实例与绘制。正式包视图按主机、模块及其代次、插槽、作用域和实际实例区分，不能为复用动态视图而伪造 `pluginRunId`。

**P0-4 已接入的边界：** `StandardClientHost` 在官方 `root` 通过 `slots.renderSlot('root', {slot, owner})` 渲染，按 `surface` 维护 `ReactNativeRoot`，提交的 ops 绑定 surface 与 client generation；`runtime.ts` 增加 `slotMount/slotRelease/slotEvent/slotOps/slotError` 和经 Dart Host 代理的 `fetchRequest/fetchResult`（仅根相对路由、允许的方法与请求头，危险头、越权路径和过期代次拒绝）。Dart 引擎新增 `requestStandardSurface`/`releaseStandardSurface`/`sendStandardEvent`/`standardTreeFor`/`standardErrorFor`，Flutter 侧以 `CordisStandardSlot` 与设置页 `CordisStandardSettingsTile` 接入；`renderer.dart` 增加 `select`/`a`/部分 CSS 兼容。样本 B 的 `settings.section` 已在 test1 验证包含真实状态文本与 `button` 交互的 React 子树，而非自动 Schema 表单。P1-2 输入补齐：`_NativeTextField` 在 IME `composing` 区间变化时发送 `compositionstart/update/end`，焦点/失焦携带当前 `value` 且失焦不再重复发送 `change`，并按 `inputMode`/`type` 选择键盘类型；`select` 递归展开 `optgroup` 并保留禁用选项。C 回退边界：`standard.ts` 在入口仍为 `pending` 且无错误文本时记录 `pending: waiting for injected services or parent slots`；`CordisStandardSettingsTile` 在加载失败时显示“界面没能加载/网页版”，进入 `CordisStandardFallbackPage` 列出包名与原因，提供“在网页版打开”（`seatWebOpenerProvider` + `DshWebTarget(sidebar: true)`）与重试（重新下发标准 Client 选择）。失败粒度为按包：`standard.ts` 仅在批次没有任何激活入口时才整体失败并释放 Host；同批中缺依赖、启动图缺入口或 pending 的包保留各自 entry 错误，已激活包的插槽与 `clientState active` 不受影响。`CordisStandardSettingsTile` 为失败包单独显示回退入口，`CordisStandardFallbackPage` 只列出失败包及原因；重试通过 `setStandardClients(force: true)` 强制重载。代次约定：`runtime.ts` 在 `clientState`（active/failed）、`slotOps`、`slotError` 中统一使用 runtime 的 `standardGeneration`，不使用新建 `StandardClientHost` 的内部 generation；否则首次加载之后再次加载时 Dart 会丢弃全部 `slotOps`，表现为页面空白。`standard.mjs` 覆盖二次 load 后代次递增且重新 `slotMount` 仍提交 ops，以及同批含失败/缺入口包时激活包仍保留并挂载。

**P1-2 模块样式资源边界：** 标准 Client Host 在 `app/cordis_native/src/module-styles.ts` 实现 `StandardModuleStyles`，通过官方 `modules.subscribeModules`/`activeRecords()` 收集已激活模块的 `meta().stylesheets`，按 owner 分组、按非 `./` 依赖边递归排序（owner 排序与官方 `DocumentStyles` 一致），交给 `styles.ts` 的 `replaceStyles` 写入 `@dsh-geek/standard-modules` 样式作用域；样式变化时 `refreshSurfaces()` 重渲染所有原生存活 surface。行为对齐官方：单条 sheet 的 `text({ asset })` 异常或 metadata 异常只使该 sheet 缺失并只记录一次；同包同路径、相同 CSS 去重，不同 CSS 时保留当前已安装文本并报告一次冲突，冲突消失后清除报告；`resolveAsset` 只接受 `/plugins/` 相对/绝对引用（拒绝 scheme、`//`、反斜杠、`#`、控制字符与 `.`/`..`），返回格式与官方默认 `require.asset()` 一致保持 `plugins/...` 相对引用，不擅自改写为绝对路径。`isolation.style` 需要浏览器 `@scope` 隔离，原生渲染器不支持，因此只记录一次“style isolation 不支持”并跳过该记录的样式，绝不降级为无作用域发布。卸载标准 Client 时 `dispose()` 退订、清空该作用域样式并释放。`standard.mjs` 覆盖依赖排序、asset 解析、坏 sheet 容错（`broken.css`）与内联样式断言；设备验证见 §4.4。

**P1-2 双会话与版本切换边界：** `standard.ts` 以 `bindingFor(sessionId)` 维护 `{key: sessionId, ctx: {sessionId}, props: {sessionId}}`，无会话时用 `noSessionBinding`；`StandardShell` 用官方 `@deepseek-ai/dsh-client-ui-renderer/src/client/bindings.tsx` 的 `ScopeBindingProvider` 包裹插槽结果，动态路径 `runtime.ts` 同样按 target 的 `sessionId` 提供 scope。`mountSurface(surface, slot, owner?, sessionId?)` 记录会话；`NATIVE_SLOTS` 中 `scope: "session"` 的插槽缺少 `sessionId` 时报 `cordis-native: session slot "<slot>" requires a sessionId`；surface 的插槽或 `sessionId` 变化会卸载旧 React root 并重建；`refreshSurfaces()`、`dispatchSurfaceEvent()` 保留 `entry.sessionId`，`dispose()` 清空会话 bindings。Dart 的 `CordisStandardSelection` 增加启动图 `rev`（`boot.rev`），`setStandardClients(graphRev:)` 检测变化并把新 `graphRev` 交给 `_loadStandardClients`；`clientLoadResult`/`clientState` 成功后保存新的 `rev`，下次 `rev` 变化会发起新的 `clientLoad` 与新 generation。`requestStandardSurface` 增加可选 `sessionId`，保存在请求表并随 `slotMount` 发送；`CordisStandardSlot` 增加 `sessionId` 并在其变化时重新申请 surface；加载失败重试携带 `graphRev: selection.rev`。自动化：`standard.mjs` 增加双会话隔离（S1/S2 dock、独立点击状态、S1 释放不影响 S2、S2 改绑 S3 重建、缺 sessionId 报错）与版本切换（rev p1→p2、旧 effect cleanup 一次、旧 surface 不再发 ops、新 bundle 新样式）断言，`multitarget.mjs` 覆盖 S1/S2/S3；Flutter 增加 2 条引擎测试（graph rev 重载、sessionId 请求/双树隔离）与 1 条插槽测试（sessionId 改绑），cordis 6 个文件共 40 项通过。聊天页 `chat_screen.dart` 现按 `sessionId` 挂载 `conversation.composer.dock`（`!readOnly && sessionId != null`）与 `conversation.hero.options`（`sessionId != null` 的空会话区），surface 名由 `cordisSessionSurface(slot, sessionId)` 生成 `slot:sessionId`；`slot_catalog.dart` 补 `heroOptions`。原生渲染器同时修复三处真实插槽暴露的问题：`Container` 仅在 `decoration != null` 时设置 `clipBehavior`（无装饰的 `overflow:hidden` 用 `ClipRect`），避免 B 激活时聊天页灰屏；按钮不再用无限宽 `Container.alignment` 造成整宽/居中拉伸；有界水平 flex 行在无 `flexGrow` 子项时对纯文本叶子使用 `Flexible(loose)` 以按 CSS 默认 `flex-shrink` 收缩。`CordisNativeEngine.releaseStandardSurface` 不再在卸载时 `notifyListeners`，避免 dispose 期间 `setState() called when widget tree was locked`。设备验证见 §4.4：真实双会话切换 `session-76544089…` ↔ `session-400969b5…` 时探针文本的 sid 隔离、cleanup 计数 1→2→3；探针升级 0.1.1 经 `pluginManager/installBundle` 后 Host 仍返回旧启动图 rev 与 V1 资源，重启引擎后刷新为 V2（深绿 `#223311` 卡片、橙色 `#cc6633` INC 按钮，点击后 count 0→1，切会话重建为 count:0、cleanup:1）。

**P1-2 无障碍与焦点边界：** `cordis_native_renderer.dart` 在节点构建外层应用 ARIA 语义：`aria-hidden="true"` 用 `ExcludeSemantics` 隐藏整棵子树；按钮用 `aria-label`（否则取纯文本）作为唯一可读标签并设置 `container`/`excludeSemantics`，避免标签与子文本重复播报；文本输入、复选框与下拉通过 `MergeSemantics` 把 `aria-label` 合并进控件语义（Android UIAutomator 上输入框标签显示为 `hint`，复选框暴露 `checked`/`enabled`，下拉暴露标签与当前选项）；`h1`–`h6`/`role="heading"` 标记 header，`role="status"`/`role="alert"` 或非 `off` 的 `aria-live` 标记 liveRegion，`role="img"`/`alt` 标记 image，普通容器 `aria-label` 暴露为容器语义标签。`_NativeTextField` 的 FocusNode 继续上报带当前值的 focus/blur，IME 合成事件保持既有单测。配置更新：标准 Client 启动图条目的 `config` 经官方同步配置传给 `apply(ctx, config)`，新图 rev 重建 Host 后应用新配置（`standard.mjs` 断言 `cfg-one`→`cfg-two` 按版本切换下发）；重复打开关闭通过 `slotRelease` 卸载 React 根并核对每次只运行一次 effect cleanup（3 轮释放/重挂载后计数精确）。自动化：`cordis_native_input_test.dart` 新增 aria labels/roles/hidden 语义断言，Flutter cordis 6 文件共 41 项与 `new_seams_test.dart` 19 项通过；设备无障碍/焦点验证见 §4.4。

| 官方插件使用的能力 | Flutter 实现与验收边界 |
| --- | --- |
| `div`、`span`、文本、简单列表 | 映射为容器、富文本和布局组件；验证顺序、换行、间距、行内字重和 React key 对应的状态 |
| `button`、`input`、`textarea` | 原生按钮、输入控件、焦点与语义标签；验证受控值、中文输入法合成、禁用态、键盘遮挡及提交事件顺序 |
| 样式与资源 | 分别验证正式模块样式、内联样式与动态 `styles.insert`；核对颜色通道、透明度、字体、边框、圆角和图片，卸载后不影响其他包 |
| `useState`、`useEffect`、Context、订阅 | 状态留在 React。Flutter 回传实例、节点与事件，旧实例的回调必须失效；对照挂载、更新与清理次数 |
| 依赖 DOM 测量、复杂选择器、Portal、Canvas、WebGL | 未验证前不声明支持。使用官方 Web 路径，不返回伪造的 DOM 或假成功 |

不要把每个 `div` 一律转换为 `Column`，也不要把 HTML 事件简化为一个 `onTap`。可见不等于可用，点击一次不得重复触发处理器或后台副作用。

### 3.4 插槽接入顺序与产品入口

| 顺序 | 真实插槽或场景 | 接入位置与通过条件 |
| --- | --- | --- |
| 首个样本 | `settings.section`、`plugins.bundle.config` 或 `plugins.row.config` 之一 | 在现有设置或插件详情页挂载。保留 `SchemaConfigAdapter`，另选确实含自定义 React 控件的样本验证新路径，不重复显示 |
| 后续 | `conversation.input.*`、`sidebar.footer.action`、`conversation.view` | 在输入区、侧栏或会话页签接入，核对焦点、键盘、排序、切换与多会话隔离 |
| 按需求 | 消息级、`chain`、`hoc`、浮层 | 选择器在 JS 中运行；保持包装顺序和 `children` 语义，禁止覆盖原生审批及权限界面 |
| 已有动态路径 | `tool.view.cordis` | 仅显示对应运行实例，见 §1.4、§3.6；不作为所有正式包的通用入口 |

在 `app/lib/plugins/seams/` 检查 `slot_catalog.dart`、`seat_inventory.dart`、`seat_planner.dart` 和 `adapters/`。先用真实父级的 `renderSlot`、owner 参数和注入服务完成官方组合，再决定展示；不按名称扫描组件后直接调用。`single`、`list`、`keyed` 的选择与排序遵守官方规则；`root`、`session`、`session-maybe` 分别验证全局、有会话和无当前会话场景。不全局取消对内置插槽的过滤，不把未知组件塞进聊天卡片。

### 3.5 安全、回退与停止条件

- **执行边界：** 现有 QuickJS 线程不是进程隔离。面向第三方开放前，验证独立受限执行进程、按信任域隔离上下文及资源上限。官方 guard、`node:vm`、FFI、独立线程或同权限子进程均不等于安全沙箱。Client 不得直接访问 Termux 文件、Shell、原始 RPC 或凭据。已安装的 Host 代码在宿主进程执行，不能依赖 Client 隔离保护它。
- **传输与故障：** 按 React commit 批量发送可序列化差异及短期事件句柄，绑定代次与序号。主线程不等待 JS。限制时间、内存、节点和消息大小；阻塞或崩溃时撤销受影响实例，保留聊天与错误提示。区分加载、守卫、渲染和服务调用失败。
- **回退决策：** 每个完整交互区域只选一个执行方。已知不支持时在执行前选择已有网页岛或官方完整 Web；当前连接无 Web 时说明原因和可用操作。若原生执行后失败，先停止旧回调、核对 Host 状态，再由用户决定是否打开 Web。禁止静默重跑、重复审批和重复提交。Web 回退不计为原生通过。
- **停止条件：** 若必须常驻隐藏 WebView 才能发现或运行插件、必须要求作者改包、存在越权或重复副作用，停止扩大该路径，记录缺失能力并保留可用的官方路径。性能对照见 §4。

### 3.6 动态 Cordis：保留已有路径，单独回归

**单 APK 交互要求：** 聊天调用原位展示、按需全屏、复用现有插件管理页。不恢复独立 Cordis 入口或总开关，不把插件默认悬浮在聊天上方。rc.4 的 [ui-cordis](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/ui-cordis/README.zh.md) 保留历史卡片和程序注册定义。没有聊天记录的定义从插件管理页打开，不伪造工具调用。

1. **接入官方运行流程。** 以 [Client Runner](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/index.ts#L181-L307) 和 [Orchestrator](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/orchestrator.ts#L333-L436) 为准。优先复用官方编排逻辑，Dart 负责传输和原生确认界面，不让 Dart 与 JS 分别执行一遍启动流程。
2. **按来源处理授权与完成通知。** 区分 `cordis/request-run` 和用户从面板直接启动。遵守 `runHostHalf` 的结果；没有客户端代码时不创建渲染环境。需要客户端时按活动实例调用 `getClientCode`，加载后按请求路径使用 `resolveRequestRun` 或 `settleUserRun`。拒绝、加载失败和等待依赖必须如实上报，不能因为已显示卡片就报告成功。
3. **准备真实的插槽父级。** 官方 [`ui-cordis`](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/ui-cordis/src/client/index.ts#L124-L136) 在 `tool.call.toolview` 的 `cordis_run` 条目下声明 `tool.view.cordis`。在隔离验证环境中建立对应的父级声明、会话绑定和 `ownerProps`，通过父级获得的 `renderSlot` 渲染子树。复用官方注册规则，不能只按名称扫描组件后直接调用函数。若无法在不加载 Web 外壳的情况下提供所需上下文，先保留 Web 路径。
4. **运行原始插件。** 使用与 rc.4 一致的 [evaluator](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/evaluator.ts#L159-L209) 和 guard 语义，保留 `apply`、依赖注入、生命周期和卸载。React 与 Hooks 必须来自同一份运行时。插件的 `host.call(method, args)` 由受信任的协调层绑定 `pluginId` 与 `pluginRunId` 后转到官方 `invoke`，不允许插件自行指定别的实例。
5. **原生绘制并回传事件。** React 仍执行函数组件、状态更新和副作用。自定义宿主把最终基础元素提交给 Flutter；Flutter 事件按实例和节点定位 JS 回调。一次点击只调用一次原插件处理器；异步返回前如已重跑或切换主机，丢弃旧结果。
6. **撤销与卸载。** 处理 `cordis/dynamic-retract`、升级替换、断连、停止和进程异常；按运行实例卸载 React 根、Cordis effect、订阅、计时器、样式和事件句柄。滚动出屏只回收展示资源，不等同于停止宿主插件。重连先和 `inventory` 对账，不自动重放有副作用的操作。

**已有实现：** `setTargets` 按目标管理 React 根和事件；Dart 保存各目标的指令树并忽略过期提交。`CordisRunCard` 与 `CordisFullscreenPage` 复用目标，`cordis_state.dart` 维护每会话最新合格卡片索引并合并待审批数。仅当前实例的最新合格卡片可交互；旧卡片保留结果或标明已被取代，回放不启动运行时。插件页有定义或待审批请求才显示动态分组，当前会话优先；无清单行时提供仅审批面板。两处审批以 Host 首个有效应答为准。`run()` 返回 `awaiting-approval` 或 `starting` 表示请求已受理，不能据此报告已渲染。

**历史验证（2026-12，test1，Cuttlefish Android 15 arm64 虚拟设备）：**

| 构建或测试 | 观察结果及限制 |
| --- | --- |
| 早期探针构建 | 临时开放 Cordis 页并注入 Host 测试插件，验证直接运行、审批、拒绝、停止、重跑、移除。正式源码不保留独立入口 |
| `0.1.7+77`，`ee768652…` | 干净启动、空动态分组隐藏。临时向设备 `@deepseek-ai/dsh-web-app/cordis.patch.yml` 注册测试 Host 插件，审批后显示 `approved native plugin`，拒绝后未运行；计数 `0→1→2→3`，`host.call` 返回 `2/4/6`；表单 `6v` 提示输入数字，列表增删 `2→3→4→3`。发现 `#rrggbb` 通道错位，蓝色偏粉 |
| `dsh-geek-0.1.7-arm64.apk`，SHA-256 `6631b562fba6cf9b4c1294e522a81d8cd32701f4b83a1361587ab83d285b0576` | 修复 `cordis_native_renderer.dart` 的 6/8 位颜色解析，补颜色回归，Flutter 定向 28 项通过。重建后再测表单输入 `6` 返回 `host 12`，按钮像素 `#2563eb`，布局按钮 `#0ea5e9`、`#e2e8f0`。已还原设备补丁并移除测试包，重新启动 `initialize` 成功 |

以上样本由 Host 程序注册，不是标准安装型插件。中文文字可见不代表中文输入法合成通过；列表可操作不代表每个行内样式都已逐项对照。设备当时没有真实 `cordis_run` 调用记录，聊天卡片、全屏和双会话审批的设备验收仍缺证据。**这些缺口不阻塞标准包主线。**

**P1-1 已接入的边界：** Android 侧 `CordisIsolatedService` 以 `android:isolatedProcess="true"` 运行；主进程只通过两条 `ParcelFileDescriptor` 管道发送三段脚本与后续 JSON 帧，不使用 Binder 大事务传递脚本。隔离进程没有应用数据/网络权限（test1 上以独立 `u0_i9xxx` UID 运行并出现 `/data/user/0/com.termux` 的 avc 拒绝），QuickJS 仍只有 `__nativePost` 与 timer 两个原生全局函数。worker 退出/被杀时管道 EOF 触发 `workerExit`，Dart 清空树与标准 Client 状态、递增 epoch，并在 60 秒内三次以内自动重启；超出预算或启动失败转为 failed，不阻塞聊天与 Host 连接。样本 C 的显式回退与原因提示已实现并设备验证（见 §4.4）。资源限制与权限拒绝：QuickJS 内存上限 64MB、栈 2MB、单次调用超时 3 秒；超时中断被 QuickJS 标为不可捕获异常且 async 函数会转为 rejected promise，因此宿主在 `JS_Call` 返回后按 `timed_out` 在 C 侧发布携带 `surface/generation/engineEpoch` 的结构化 `timeout` 消息（`cordis-native: script call timed out`），JS 无法捕获或伪造；连续超时超过宽限窗口仍有 `_exit(124)` 兜底，交由 `workerExit` 自动恢复。堆上限耗尽抛 `out of memory` 经 runtime 捕获为 `slotError`；fetch 桥只允许 Host 根相对路由，越权 URL 报 `cordis-native fetch: only root-relative Host routes are supported`。Dart 对 `timeout`/`slotError` 采用粘性错误：`CordisStandardSlot` 显示“界面显示出错”和“重试”，后续同 surface 的 `slotOps` 不会清掉错误，只有重新申请/释放 surface（重试）或连接重置才清除，避免异常处理前已排队的 React 状态更新把错误覆盖。test1 实测：死循环 3 秒后显示超时错误并可重试恢复；堆分配循环触发 `out of memory` 并可重试恢复；越权 fetch 返回拒绝；全过程 app 与隔离服务进程存活，重试后 B 内容恢复（§4.4）。

## 4. 验收与交接

### 4.1 标准安装包主线

使用无探针、未改设备引擎的候选 APK 和独立测试账号、profile。官方 Web 作行为基准，Geek 网页岛作回退和性能对照，Flutter 路径单独记录。每个样本按实际适用的项目判定，不用一个包的成功代替整个生态。

- [x] **P0-1** 首装、引擎重启、App 冷启动、从旧版覆盖升级均保留选择与配置；迁移失败可恢复，内置 RPC 可用。
- [x] **P0-2** 固定 §2.2 三类样本，记录同包摘要和官方基准。验证安装确认、拒绝、版本不兼容、启停、卸载及重启后的真实运行状态（见 §2.2、§4.4；Geek 的 Client 加载与原生交互仍由 P0-3/P0-4 验证）。
- [x] **P0-3** 有证据依次确认启动图条目、原始 Bundle 抵达、模块物化、入口激活、真实插槽注册；断连或切 Host 后旧响应无效（test1 B 交换 `clientState active`/四插槽日志；旧 epoch/requestId 与卸载在 Node/Dart/Flutter 测试覆盖）。
- [x] **P0-4** 在样本 B 的原始插槽操作自定义 React 控件。以客户端加载记录、Flutter 节点提交、可见结果和实际调用次数交叉确认；关闭 Web 探针仍可完成，截图本身不足以证明原生渲染（test1 的 `settings.section` 原生页面显示“大肥鱼/已启用/635”等 React 控件，`停用`→`启用` 触发实际更新并恢复；证据见 §4.4）。
- [x] **P1-1** 受限进程崩溃、资源超限、越权请求均可控；旧回调无效。样本 C 回退或提示原因，不重复执行。未通过不对不受信任的第三方包开放。（test1 最终 APK `4c213752…`：worker kill 自动恢复、3 秒死循环超时错误+重试恢复、64MB 堆分配 `out of memory`+重试恢复、越权 fetch 拒绝、app 与标准宿主存活；旧 epoch 回调由单测覆盖；§3.5、§4.4）
- [x] **P1-2** 核对输入合成、字体颜色、焦点、无障碍、配置更新、资源加载、异步错误及双会话隔离。重复打开关闭后无持续增长的订阅或句柄。（已通过：输入合成/字体颜色/焦点/无障碍/配置更新/资源加载/异步错误及重复释放 cleanup 自动化，无障碍/焦点设备验证，真实双会话切换与探针 0.1.0→0.1.1 版本切换设备 UI 验证；备注：真实 Host 升级版本后需重启引擎才会刷新启动图与服务端客户端资源，热切换限制已记录）
- [x] **P1-3** 调试与正式安装的归档摘要一致；新版本验证前不影响正式实例；覆盖更新后旧实例不可交互，失败能恢复。（test1 市场 `local-tone@0.1.0→0.1.1`：更新成功进入需重启提示，旧标准 Client 立即卸载为 `clientState idle/stale`，重启引擎后恢复；失败恢复旧版与不提前清空由单测覆盖；证据见 §4.4）
- [ ] **P2** 每增加一个插槽，记录实际父级、作用域、插件版本、支持能力、回退原因和测量结果。未验证的插槽不得标为已适配。

### 4.2 动态路径独立回归

仅在存在真实触发来源时验收对应能力；缺少来源标为“阻塞”。不以历史回放或测试注入代替产品验收。

- [ ] 在聊天中触发运行，检查卡片位于调用原处，默认展开，可折叠并随消息滚动；重进会话不重跑，旧卡片不能操控新实例。
- [ ] 输入中文草稿并操作计数器，切换全屏、返回、滚出再滚回；草稿、计数和聊天位置保留，一次点击只触发一次 `host.call`。全屏中停止或重跑后旧回调无效。
- [ ] 在两个会话发起审批，分别从聊天和插件页批准或拒绝；核对角标、原位状态、重复应答和无对应聊天卡片的请求。
- [ ] 从空列表开始，验证动态分组按需出现，打开无聊天卡片的插件、定位来源会话、停止、重跑、确认删除，清空后分组消失；全程无独立 Cordis 入口或总开关。

### 4.3 自动化、构建与设备验证

下列是现有回归入口，不是标准包通过的证据。先按 [BUILDING.md](../BUILDING.md) 准备前端、Flutter 依赖、测试字体和 QuickJS 主机引擎。每段命令在标注的目录执行；按改动范围选择，同时补对应新用例。

```sh
# 仓库根目录：profile 初始化、模板迁移、备份恢复与锁测试
bash single-apk/tests/native-profile-smoke.bash

# 仓库根目录：安装器控制流
bash single-apk/tests/provision-smoke.bash

# dsh-geek/packages/dsh_client/：补 rc.4 启动图、失败回执、错误归属夹具
dart test test/plugins_api_test.dart test/client_inventory_api_test.dart test/cordis_api_test.dart

# dsh-geek/app/cordis_native/：修改运行时后先按 BUILDING.md 重建 JS 和主机引擎
node test/protocol.mjs
node test/smoke.mjs
node test/orchestrator.mjs
node test/multitarget.mjs
node test/quickjs-smoke.mjs

# dsh-geek/app/：DSH_TEST_FONT_DIR 指向 Light、Regular、Bold 三套 Noto Sans CJK 字体
flutter test --no-pub test/plugins/seams/slot_catalog_test.dart test/plugins/seams/seat_planner_test.dart
flutter test --no-pub test/plugins/native/cordis_native_tree_test.dart test/plugins/native/cordis_native_engine_test.dart test/plugins/native/cordis_native_sheet_test.dart test/cordis/cordis_run_card_test.dart
```

新增测试至少覆盖一份未经改写的官方格式 Client 产物、缺失依赖、版本切换、重复装卸与 Web 回退。改动前端后核对 `export/upstream-files`，按 [构建说明](../BUILDING.md) 刷新 `export/geek.patch` 并从 [固定提交](../export/upstream-revision) 验证可还原。不要手改生成的 JS 或 APK；核对安装包内 AOT、JS、原生库与本次输入一致。

**g98 服务器全量构建（2026-12-20 起；下次编译全部在服务器完成）：**

- **位置：** `g98`（`root@amazingelder.cc`，SSH 密钥 `~/.ssh/id_ed25519`）的 `/root/g98-build/`。`DSH-Geek/full-android-build/` 内含 `sdk/`（platforms 34/35/36、build-tools 36.0.0、NDK 28.2.13676358）、`flutter/`（仅构建所需的 `packages/flutter_tools/gradle`、`bin/cache/artifacts/engine/android-arm64/flutter.jar` 与 engine stamp 等）、`gradle-9.3.1/`、`gradle-home/`（含 Gradle build cache）、`project/`（已 stage 的 Android 工程）、`rk-out/`、`hook-out/` 和构建脚本；`DSH-Geek/full-runtime/build`、`DSH-Geek/g1/src`、`DSH-Geek/g1/build/local-probe.keystore`、`DSH-Geek/dsh-geek/app/build/full-assets-0a6v3jd_/flutter_assets` 为运行/资源输入。`DSH-Geek-single/single-apk/` 为单 APK 脚本与资产，`/root/g98-build/termux-base.apk` 为 Termux 基线 APK。`kernel/` 存放 `src`、`rk-compile.sh`、`downloads/rk-compiler-dart-sdk-linux-arm64.zip` 和 `out/`；`tools/gen_snapshot` 使用 `ani1nonly/flutter-arm64-artifacts` 3.50.1 的 glibc aarch64 产物（engine `4d35714800b9266b6693a58e1225ecd7e9e45ed7`，归档 SHA-256 `b878952ec576579fdb21ac38040b55aff79679ab318552a10460d4f98d2f0f68`），版本记录在 `tools/gen_snapshot.engine.version`。`/data/data/com.termux/files/home/DSH-Geek` 与 `DSH-Geek-single` 在 g98 上是指向上述目录的符号链接，使现有配置里的绝对路径直接生效。
- **主机工具：** Armbian 13 aarch64；已安装 `openjdk-21-jdk-headless`（`JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64`）、`cmake`、`ninja-build`、`zip`。构建阶段已部署 NDK/Android SDK/build-tools/Gradle；所有编译临时目录设在 `/root/g98-build/**/tmp`（NVMe），不使用 tmpfs `/tmp`。
- **一键构建：** 在 g98 执行 `bash /root/g98-build/build-all-g98.sh`（入口参数和日志见 `/root/g98-build/build-all-g98.sh`）。脚本先删除 `kernel/out` 与 `rk-out/libapp.so`，再并行执行 kernel/AOT 与 Gradle 前置任务：
  1. 后台 `kernel/`：`HEAP_MB=7168 bash rk-compile.sh kernel`，随后用 glibc `tools/gen_snapshot --old_gen_heap_size=7168 --deterministic --snapshot_kind=app-aot-elf --elf=out/libapp.so out/app.dill` 生成 AOT，复制到 `rk-out/libapp.so` 并执行 `check-aot.py`。
  2. 前台 `run-gradle-prep.sh`：`:app:compileArm64ReleaseKotlin`、`:app:compileArm64ReleaseJavaWithJavac`、`:app:processArm64ReleaseResources`、`:app:buildCMakeRelease[arm64-v8a]`、`:jni:buildCMakeRelWithDebInfo[arm64-v8a]`。这些前置任务不依赖 `stageRemoteFlutterArm64Release`、`copyFlutterAssetsArm64Release`、`copyJniLibsflutterBuildArm64Release`，因此可在 `rk-out/libapp.so` 生成前运行。
  3. 两者完成后执行 `run-gradle.sh`：`assembleArm64Release`，使用 `--parallel --max-workers=8`、4GB Gradle 堆、`-Pkotlin.incremental=true`，并用 `g98-speed.gradle` 禁用 `lintVital*`（不影响 APK），保留 Gradle build cache。
  4. 执行 `run-single-apk.sh`：在 g98 用 Java/Kotlin/d8/NDK clang/zip/apksigner 完成单 APK；脚本会先按新产物 SHA-256 更新 g98 侧 `single-apk/build.py` 的 `GEEK`/`MERGED` 校验值。
- **输入同步边界：** 本机只负责修改源码、刷新并同步输入（`python3 rk-src.py`、`python3 stage.py` 后的 `project/`、`full-assets`、`hook-out`、`single-apk/` 源文件与 `artifacts/` 等）；kernel 编译、AOT、Gradle 编译/打包和单 APK 组装全部在 g98 执行。当前 g98 未配置可运行的 glibc Flutter CLI，`flutter_assets` 与 `hook-out`（native assets）仍作为预生成输入同步，不重新生成；修改 assets/依赖/钩子时需先在本机更新这些输入。
- **输出与证据：** APK 输出到 `/root/g98-build/DSH-Geek-single/single-apk/build/dsh-geek-0.1.9-arm64.apk`；分段日志在 `/root/g98-build/logs/{kernel,aot,gradle-prep,gradle-g98,single-apk,overlap-run}.log`，汇总在 `/root/g98-build/BUILD-RESULTS.txt`；构建脚本会打印各阶段与总耗时。`/root/g98-build/g98-flutter.png` 为 test1 启动冒烟截图。
- **实测（2026-12-20，清理 `project/app/build`、停 test1）：** 并行阶段 263s（kernel 2:17 + AOT 2:05，完全覆盖 46s 的 Gradle prep），最终 assemble 67s，单 APK 54s，总计 **384s / 6:24**；同状态串行约 7:10。Gradle build cache 命中 189 个任务时 prep 仅 46s；冷 prep 最长约 4:23 可由 kernel/AOT 覆盖。该次产物 SHA-256 `b4045f8b99d0381fc3e74b7a118b854236c33daf18fc48622bf539c6539892f7`，仅作构建验证未重新安装 test1。
- **test1 控制：** 编译前可执行 `bash /root/g98-build/stop-test1-vm.sh`（即 `systemctl stop dsh-cvd-test1-vm14.service`）释放约 4–6GB 内存；需要恢复时执行 `bash /root/g98-build/start-test1-vm.sh` 重新创建 transient 单元。`g98` 上 SSH 连接长时间无输出时用后台脚本+日志轮询，避免连接中断导致误判。

**性能与放量：** test1 用于功能回归，另在同一台 Android arm64 实体设备上，使用同一包、引擎、构建模式和操作序列对照官方 Web、网页岛与原生。分别记录冷启动到首次可交互、热重开、点击到下一帧、滚动慢帧比例、总 PSS 增量和关闭后的内存变化。统计 App、JS 与 WebView 渲染进程，扣除同一空闲基线，报告样本数、中位数和 P95。先确认行为一致与隔离有效，再依据相对网页岛的实测收益决定是否扩大覆盖。

### 4.4 每轮交接记录

每轮按下表追加一行，结论用“原生通过 / 仅 Host 通过 / Web 回退 / 失败 / 阻塞 / 未测”，未测项不打勾。若任务只验证迁移或模块加载，明确写“该步骤通过”，不写“原生通过”。证据仅留脱敏日志、截图或测试输出位置，不记录凭据、插件源码或会话正文。

| 日期、任务、设备、构建摘要 | 插件版本、来源、包摘要 | 官方对照与 Geek 实际路径 | 验证步骤、预期与实测、证据位置 | 结论、阻塞点、下一步 |
| --- | --- | --- | --- | --- |
| 2026-12-19，P0-1，test1（Cuttlefish Android 15 arm64），候选 APK SHA-256 `5702d84c72aac71bb9d6a10a6dc8b064e391ff77c66cf165c807a3d60e22cfbe` | `dsh-context@0.95.3`（npm，经官方 `pluginManager/installBundle`；本轮未单独记录归档摘要） | 官方管理器安装；Geek 使用同一 Host 管理器、`geek-native` profile 与 native RPC 连接。仅验证 profile 持久化，未声明原生渲染 | 旧 APK 先复现：重启后手动追加的依赖与 patch 行被覆盖。新 APK：全新 profile 初始化写入模板与基线；安装后记录 `dependencies`、`dsh.profile.bundles`、`pnpm-lock.yaml`、`listPlugins`；引擎重启哈希不变；停用后重启仍停用且依赖保留；APK `install -r` 后仍保留；卸载后重启不复活；篡改 `@dsh-geek/native-rpc/lib/index.js` 后自动修复；native `initialize` 返回 `ok=true`。`native-profile-smoke` 87 项通过。证据：test1 profile 文件、test1 RPC 回执与 logcat；本轮设备操作日志未保留完整副本 | 该步骤通过；未做标准包原生交互（P0-2/P0-3），失败恢复由主机用例覆盖；下一步固定样本 A/B/C 并核对 rc.4 `pluginManager/*` 回执 |
| 2026-12-19，P0-2，test1（Cuttlefish Android 15 arm64），沿用候选 APK SHA-256 `5702d84c72aac71bb9d6a10a6dc8b064e391ff77c66cf165c807a3d60e22cfbe`（本轮未重建 APK；客户端 `platforms`/`unmet` 解析扩展仅进入源码与单测） | A `dsh-claude-preset@1.0.4`（SHA-256 `54f1fa5a8a68f436d156ffc8849a1df96169f3e84e3e1a230a425ebb6ee2be81`）、B `dsh-persona-dafeiyu@0.9.0`（`64f0d8c5365af0934156a6e79d871bc2da343f2e81067f3be3e4e89d8e89b737`）、C `dsh-xingxi@0.4.9`（`b723754f6c958f2eee5527fa63e0bd04175c99799f1c187c51c65dba74f46194`）、不兼容 D `dsh-local-history@0.1.5`（`25e29ff0ce8c7525aeba84768ed3aeb6b5613211d82b9bcd56830811f097b2e1`）；均为 npm registry 同归档 `.tgz` | 官方 DSH `0.3.0-rc.4` `dsh web`（独立 DSH_HOME）与 Geek `geek-native`（test1 native RPC/UI）使用同一归档、同一官方 `pluginManager/*` 流程。官方 Web 为行为基准；Geek 仅验证 Host 行、列表、开关与持久化，尚未加载标准 Client Bundle | 官方与 Geek 均完成 A/B/C `installBundle`（`applied`）、`setBundleEnabled` false/true（关闭后 `installed:true, enabled:false`、rows 无 `entryId`、listPlugins 行消失；开启后恢复 `fiberPhase:active`）、A 行级 `setPluginEnabled` 关/开、同 A 重装 `already-installed`、D 安装 `incompatible-version`（profile 文件与 node_modules 恢复）、未知 bundle `operation-error`、移除 `@deepseek-ai/dsh-base` `not-removable`、C `removeBundle` 后再装回同一归档；官方 Web 截图确认 A 预设菜单“Claude Code”、B 设置页“大肥鱼”、C“星汐”星图及 1 个 canvas；Geek 截图/UI 确认三项已安装列表与 C 开关，重启官方 Web 与 test1 引擎/App 后三项仍 installed/enabled 且 Host active，Geek `agentPresets/list` 含 `claude-code`、profile 的 `package.json`/`pnpm-lock.yaml`/`cordis.patch.yml`/`cordis.yml` 哈希不变。`dart test test/plugins_api_test.dart` 17 项通过、`dart analyze` 无问题。证据：`/data/data/com.termux/files/usr/tmp/opencode/p02-samples/rc4-receipts/`（官方回执）、`.../geek-receipts/`（test1 回执）、`.../test1-profile-before-restart.txt` 与重启后哈希、`.../official-*.png`、`.../test1-plugins.png`（均为临时脱敏/无凭据位置） | 该步骤通过（安装/拒绝/不兼容/启停/卸载/重启的官方与 Geek 管理对照）；Geek 的 Client 加载、原生渲染和实际交互未验证（阻塞于 P0-3/P0-4）；下一步 P0-3，并重建包含客户端解析扩展的 APK |
| 2026-12-19，P0-3，test1（Cuttlefish Android 15 arm64），APK SHA-256 `b3d89acb1e03cc49615a685b9b103dccbda43e7bcce7a2c6a95da560ce6ec716`（候选 `b1451f86…` 为同源诊断版） | B `dsh-persona-dafeiyu@0.9.0`（归档 SHA-256 `64f0d8c5365af0934156a6e79d871bc2da343f2e81067f3be3e4e89d8e89b737`；Geek 本机 Host 启动图 rev `4ffe696355e0`、`/` 52737 字节、B Bundle 78183 字节；官方 rc.4 Web 启动图 rev 为 `18d6e89c4bcd`） | Geek 原生路径：Dart 经当前连接的认证 HTTP 载体读取 `__DSH_BOOT__` 与 `/plugins/??…` 脚本，不启动 WebView；JS 经官方 `ClientModuleSystem` 推进官方 Bundle，不经过官方 Web 页面。修复：`NativeHostCarrier` 实现 `DshPageCarrier`（本机 token 懒登录）、`getBounded` 保留原始查询串、页面读取启用 gzip 解压、QuickJS 补 `structuredClone` | 设备：设置→插件页 logcat 显示 `clientState idle → loading` 后 `clientState active ok=true entries=[dsh-persona-dafeiyu:active] slots=[root=?,settings.section=dafeiyu,conversation.composer.dock=persona-dock,shell.overlay=persona-picker,conversation.hero.options=persona-hero]`；诊断版确认本机载体 `kind=native can=true`、`boot=true`，随后定位并修复 `structuredClone is not defined`；`readWebBoot` 曾因页面 gzip 返回 null，修复后恢复并加入压缩响应单测。测试：`packages/dsh_client/test/client_inventory_api_test.dart` 31 项通过；`app/cordis_native/test/standard.mjs` 通过；`app/test/plugins/native/cordis_native_standard_test.dart` 7 项通过；相邻 Flutter 测试 27 项通过；`export/upstream-files` 已补 51 条。证据：设备 logcat（22:24:57–22:24:59）、`/data/data/com.termux/files/usr/tmp/opencode/p03-probe.mjs` 与 `p03-boot-graph.json`/`p03-bundle-b.js`、`p02-samples/` | 该步骤通过（本机标准 Client 加载与四插槽占用已在设备确认；旧响应丢弃和卸载由单测覆盖）；下一步 P0-4：把收集到的插槽 occupants 接入原生绘制与交互，并保留 C/不支持界面回退官方 Web |
| 2026-12-19，P0-4，test1（Cuttlefish Android 15 arm64），APK SHA-256 `67aac4cd3b075ce55b1138ba8affbe48fe65ac539fb989112aaa5ad79a4216ba`（GEEK 中间 APK `28e8b776c82b24bc5a58a8d5657238fea5c1a633a37fc76bab94f95b78a7986a`；最初未同步 `full-assets` 的 `6269c904…` 仅用于诊断，未作验收） | B `dsh-persona-dafeiyu@0.9.0`（归档 SHA-256 `64f0d8c5365af0934156a6e79d871bc2da343f2e81067f3be3e4e89d8e89b737`；本机 B 的 `settings.section` occupant `dafeiyu`/label `大肥鱼`/module `dsh-persona-dafeiyu`） | 官方 rc.4 Web 作为交互基准（B 的设置页）；Geek 原生标准 Client 路径，不启动 WebView：JS `slotMount`→`StandardClientHost.updateSurface`→`slotOps`/`fetchRequest`→Dart `requestWebResource`→Host `/api/dsh-persona-dafeiyu/...`→`fetchResult`→`slotOps` | 设备：logcat 出现 `clientState active ok=true entries=[dsh-persona-dafeiyu:active] slots=[root=?,settings.section=dafeiyu,conversation.composer.dock=persona-dock,shell.overlay=persona-picker,conversation.hero.options=persona-hero]`；设置→能力→`大肥鱼` 可打开原生页，UI dump 显示真实 React 内容（当前生效/已启用/635/人设库文件/人设列表等）与 `停用`、`启用`、`设为当前` 控件；点击顶部 `停用` 后显示“已更新”，状态变“当前人设已被停用…”，字数/合计注入变 0，按钮变 `启用`；点击 `启用` 恢复“已启用/635”，按钮变回 `停用`；返回再进入页面重新挂载成功。测试：`node app/cordis_native/test/standard.mjs`（含新增 surface mount/fetch/event/release 断言）通过；`packages/dsh_client/test/client_inventory_api_test.dart` 35 项通过；`cordis_native_standard_test.dart` 8 项、`cordis_standard_slot_test.dart` 1 项及相邻 Flutter 回归共 37 项通过；`dart analyze` 仅余既有信息级 lint。构建注意：`prebuilt.gradle` 读取 `app/build/full-assets-0a6v3jd_/flutter_assets`，每次改 `app/assets/cordis/cordis-native.js` 后须先同步该 `flutter_assets/assets/cordis/cordis-native.js`，否则 APK 会打入旧 asset。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-p04.xml`、`logcat-p04-final.txt`（临时）、`p03-boot-graph.json`/`p03-bundle-b.js`、`render-b.mjs` | P0-4 首轮通过（B `settings.section` 的原生 React 绘制、交互更新、恢复与重挂载已确认；其他插槽、输入法/CSS 全量、C Web 回退未在本轮验收）；下一步 P1-1/P1-2/P1-3，继续保留未支持能力的 Web 回退 |
| 2026-12-20，P1-1 + P1-2（首轮），test1（Cuttlefish Android 15 arm64），APK SHA-256 `f475975772b641796e23ee47a09e4950f8e245298ee544e72d9e8325abf88bd1`（GEEK `ad626ae8fdf76884e3d6b679c999f498b2077ebb3c6e3a8b093b81347059e751`；MERGED `0733d0b033a07dc1bb9784e869c45de68445e3e8929176a2bd7787410c95e927`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3；`settings.section` occupant `dafeiyu`） | Android 隔离进程：`CordisIsolatedService` 以 `isolatedProcess=true` 运行 QuickJS；主进程经两条管道传输 prelude/library/bootstrap 与 JSON 帧；Dart `workerExit` 有界重启；标准插槽与 `fetchRequest/fetchResult` 路径保持 P0-4 | 设备：最终 APK 初次运行确认独立进程 `u0_i9012`（`ps` 显示 `com.termux:…CordisIsolatedService`），logcat 出现孤立 UID 对 `/data/user/0/com.termux` 的 avc 拒绝且 B 的 `clientState active`、四插槽仍在；原生页面显示“大肥鱼”真实 React 控件。故障：对 worker PID `8185` 执行 `kill -9`，主进程 PID `7897` 未退出；logcat 依次为 `clientState failed … error=worker-exit:cordis-native: worker exited` → 新 worker PID `8340`（`u0_i9013`）→ `loading` → `active`，UI dump 再次出现“当前生效/人设库文件”等页面内容。首次构建的 P1-1 APK 也已验证 `停用/启用` 更新路径；最终 APK 复验了原生页面与崩溃自动恢复。测试：Flutter 相关 7 个文件共 41 项通过（含新增 `cordis_native_input_test.dart` 3 项：IME 合成事件/受控值、失焦不重复 change、optgroup/禁用 option；`cordis_native_standard_test.dart` 9 项含 workerExit 恢复与旧 epoch 丢弃）；`client_inventory_api_test.dart` 35 项通过；`node app/cordis_native/test/standard.mjs` 通过；`dart analyze` 仅余既有信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/logcat-p11-final.txt`、`ui-p11-final.xml`（临时）、`render-b.mjs` | P1-1 首轮通过（隔离进程、崩溃恢复、旧回调失效；资源超限/权限拒绝的专门设备用例与样本 C 回退仍缺）；P1-2 首轮通过输入法/焦点/select 单测；下一步补样本 C 回退、模块样式资源、双会话/版本切换，并保持未验证能力走官方 Web |
| 2026-12-20，P1-2（样本 C 显式回退），test1（Cuttlefish Android 15 arm64），APK SHA-256 `4db33af73e946080ed8073ffe8da7011ccbee25bc01618c1c107302fbda40f72`（GEEK `d0718453b6fea971ab19965b940647ac28b3e2d20ea7e0418f13113bab01bb67`；MERGED `0733d0b033a07dc1bb9784e869c45de68445e3e8929176a2bd7787410c95e927`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、C `dsh-xingxi@0.4.9`（归档 SHA-256 `b723754f6c958f2eee5527fa63e0bd04175c99799f1c187c51c65dba74f46194`） | 官方 rc.4 Web 作为回退目标；Geek 标准 Client 路径：C 的入口因缺少注入服务和父插槽停在 `pending`，整批标准 Client 失败时设置页给出原因并可打开官方 WebView | 设备：在插件页开启 C 后 logcat 为 `clientState failed ok=false entries=[dsh-persona-dafeiyu:active,dsh-xingxi:pending] slots=[root=?,settings.section=dafeiyu,…] error=entry-failed:dsh-xingxi: pending: waiting for injected services or parent slots`；设置页出现“界面没能加载/网页版”条目；点击进入回退页，UI dump 显示标题“界面没能加载”、原因文本、`在网页版打开` 与 `重试`；点击“在网页版打开”后进入官方 DSH Web（页面 UI 显示会话/聊天内容与“返回 DSH Geek”）。随后关闭 C，logcat 回到 `clientState active ok=true entries=[dsh-persona-dafeiyu:active]`。测试：`node app/cordis_native/test/standard.mjs` 通过；Flutter 相关 7 个文件共 42 项通过（`cordis_standard_slot_test.dart` 2 项，含失败回退页打开官方 Web；新增 `cordis_native_input_test.dart` 等保持通过）；`dart analyze` 仅余既有信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-p11c.xml`、`ui-p11c-fb.xml`、`ui-p11c-web.xml`、`logcat-p11c.txt`（临时），`probe-c.mjs` | P1-2 的样本 C 显式回退通过（原因提示、设置页回退入口、打开官方 Web 已验证）；阻塞点：当前失败粒度为整批标准 Client，C 与 B 同开时 B 的原生页面也进入回退页，按包隔离待补；下一步模块样式资源、双会话/版本切换、资源超限/权限拒绝设备用例 |
| 2026-12-20，P1-2（重载代次修复），test1（Cuttlefish Android 15 arm64），APK SHA-256 `2515e60d22ac6cb44c8d298b2efa92c891516b9a930b2b52a748ccbdf7b36fd0`（GEEK `6433ac1a7d633c9ea2b11472ab480ce1406400cf5b9a03e1d9b6e2306329d9d8`；MERGED `0733d0b033a07dc1bb9784e869c45de68445e3e8929176a2bd7787410c95e927`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、C `dsh-xingxi@0.4.9`（归档摘要同 P1-2 样本 C 行） | Geek 标准 Client 重载路径：在插件页启停 C 触发标准 Client 重新加载；`runtime.ts` 统一用 runtime `standardGeneration` 发布 `clientState`/`slotOps`/`slotError` | 先复现：在旧 APK 上开启再关闭 C 后设置页出现“大肥鱼”条目，进入后页面空白；根因是 `StandardClientHost` 每次新建其内部 generation 恒为 1，第二次加载后 runtime 的 `standardGeneration` 为 2，Dart 按 generation 丢弃全部 `slotOps`。修复后重跑同样步骤（启用 C → 回退页 → 关闭 C → 设置→大肥鱼）：页面正常渲染真实 React 内容（`人设`、`当前生效`、`人设名 大肥鱼 内置`、`状态 已启用`、`段落位置 dafeiyu:perso…`、`不启用全局人设` 等），logcat 恢复 `clientState active ok=true entries=[dsh-persona-dafeiyu:active]`。测试：`node app/cordis_native/build.mjs` 与 `node app/cordis_native/test/standard.mjs` 通过（新增二次 load 断言：reloaded generation = loaded+1、active state 携带该 generation、重新 slotMount 提交的 slotOps generation/engineEpoch 一致）；Flutter 42 项保持通过。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-dly-after.xml`、`ui-dafeiyu3.xml`、`logcat-p11d.txt`（临时） | 重载后空白问题根因修复并设备验证通过；下一步仍为按包失败隔离、模块样式资源、双会话/版本切换、资源超限/权限拒绝设备用例 |
| 2026-12-20，P1-2（按包失败隔离），test1（Cuttlefish Android 15 arm64），APK SHA-256 `0c7f459883f847cd5fb8cd49108d14059f08da3110439a07870cb0bed0324024`（GEEK `835f2c13a17de848a5b7d48105c8018af870898177f79ad6e02edaa73be31a6f`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、C `dsh-xingxi@0.4.9`（归档摘要同 P1-2 样本 C 行） | 官方 rc.4 Web 仍为回退目标；Geek 原生标准 Client 使用同一 Host 加载 B+C：B active、C pending，设置页同时显示 B 原生入口与 C 的回退入口 | 设备：`adb install -r` 成功（versionCode 79 / versionName 0.1.9，保留已安装插件与配置）；启动后 `clientState active ok=true entries=[dsh-xingxi:pending,dsh-persona-dafeiyu:active] slots=[root=?,settings.section=dafeiyu,conversation.composer.dock=persona-dock,shell.overlay=persona-picker,conversation.hero.options=persona-hero]`；设置→能力同时显示“大肥鱼”和“界面没能加载 / dsh-xingxi / 网页版”，无 B 的失败条目；点击“大肥鱼”仍打开原生 React 页面（人设、当前生效、人设名 大肥鱼 内置、状态 已启用、635、人设库文件）；返回并点击失败条目进入回退页，仅显示 `dsh-xingxi: pending: waiting for injected services or parent slots` 与“在网页版打开/重试”，点击“在网页版打开”后官方 DSH Web 显示会话与聊天内容并可“返回 DSH Geek”；关闭 C 后 logcat 回到 `clientState active ok=true entries=[dsh-persona-dafeiyu:active]`，设置页只剩“大肥鱼”且不再显示失败条目。初版候选曾在仅 B 激活时误显示失败条目，修正 `_standardFailures` 后重建最终 APK 复测通过。测试：`node app/cordis_native/build.mjs`、`node test/standard.mjs`（新增混合成功/缺依赖/缺入口条目仍保留激活包并成功 `slotMount` 的断言）、`node test/protocol.mjs` 通过；Flutter 相关 7 个文件共 44 项通过（新增全激活无失败条目、混合状态 B 原生绘制/仅 C 回退/重试强制重载断言）；`dart analyze` 仅余既有 `flutter/material.dart` 信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-019b-settings2.xml`、`ui-019b-dafeiyu.xml`、`ui-019b-fallback.xml`、`ui-019b-web3.xml`、`ui-019c-settings2.xml`、`logcat-019-isolation.txt`（临时） | 按包失败隔离实现并通过设备验证；剩余 P1-2 模块样式资源与双会话/版本切换、P1-1 资源超限/权限拒绝设备用例待补 |
| 2026-12-20，P1-2（模块样式资源），test1（Cuttlefish Android 15 arm64），APK SHA-256 `3fc1e69a292f9440a4339a3519c5608bdfbbe6671b43aca81412f9d77154482d`（GEEK `a33fea9b56fb75406372156c2cf21ce4ec3b8b168b377c6e9cb65739d6776668`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、样式探针 `dsh-geek-style-probe@0.1.1`（本机临时归档 SHA-256 `6ef357d982e73fedbcdd5711b97fb155c897f39a879ce9661ea069adfcbb14ed`，`meta().stylesheets` 提供 `.probe-card { padding: 14px; background-color: #112233; border-radius: 8px }` 与 `.probe-title { color: #ff0000; font-weight: 700 }`，`text({ asset })` 断言 `plugins/dsh-geek-style-probe/assets/probe-123456789abc.svg` 原样返回） | Geek 标准 Client 原生路径：探针经官方 `pluginManager/installBundle` 启用，`clientState active entries=[dsh-geek-style-probe:active,dsh-persona-dafeiyu:active]`；`StandardModuleStyles` 收集 `meta().stylesheets` 写入 `standard-modules` 作用域，React 原生绘制使用 CSS 类计算样式；官方 Web 回退路径不变 | 设备：`adb install -r` 成功（保留 B 与探针）；安装探针后 logcat `clientState active ok=true entries=[dsh-geek-style-probe:active,dsh-persona-dafeiyu:active] slots=[root=?,settings.section=style-probe+dafeiyu,conversation.composer.dock=persona-dock,shell.overlay=persona-picker,conversation.hero.options=persona-hero]`；设置→能力→`style-probe · 大肥鱼` 打开原生页，UI dump 含 `STYLE_PROBE_OK` 与人设页内容，截图确认探针卡片为深色（`#112233`）圆角卡片、内边距 14px、标题 `#ff0000` 粗体，样式来自模块 sheet 而非内联 props（`screen-019f-probe.png`）。首版实现把 `resolveAsset` 返回成 `/plugins/...`，与官方默认 `require.asset()` 的 `plugins/...` 不一致，探针在官方 Web 报 `unexpected asset` 且暴露语义偏差；修正为保持官方相对格式后重建最终 APK 复验通过。测试：`node app/cordis_native/build.mjs`、`standard.mjs`（styled 插件断言 card 样式 `{padding:'14px',backgroundColor:'#112233',borderRadius:'6px'}`、title `{color:'#ff0000',fontWeight:'700'}`、坏 sheet 容错与 asset 原样返回）、`protocol.mjs` 通过；Flutter 相关 6 个 cordis 文件 37 项及 `new_seams_test.dart` 19 项通过（无 Dart 行为改动）；`dart analyze` 仅余既有 `material.dart` 信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/screen-019f-probe.png`、`ui-019e-settings.xml`、`ui-019e-probe-page.txt`、`logcat-019f-style.txt`（临时），探针归档 `.../dsh-geek-style-probe-0.1.1.tgz`；验证后已通过 `pluginManager/removeBundle` 移除探针 | 模块样式资源实现并完成设备验证（正式 `meta().stylesheets`、asset 语义、坏 sheet 容错与原生渲染确认；`isolation.style` 原生作用域仍未支持并以记录跳过）；剩余 P1-2 双会话/版本切换、P1-1 资源超限/权限拒绝设备用例待补 |
| 2026-12-20，P1-2（双会话隔离与版本切换，自动化），本机 Node/Flutter（与最终候选 APK `4c213752…` 同源） | 测试插件：S1/S2/S3 会话槽（`conversation.composer.dock` 等）与启动图 rev p1→p2 两版标准 Client | Geek 标准/动态 Client：`ScopeBindingProvider` 按 `sessionId` 绑定独立 React scope；Dart `CordisStandardSelection.rev` 驱动 `setStandardClients(graphRev:)` 重载标准 Client；`slotMount` 携带 `sessionId`；缺 `sessionId` 的 session 插槽报错 | 测试：`node app/cordis_native/test/standard.mjs`（双会话 S1/S2 隔离、S1 释放不影响 S2、S2 改绑 S3 重建、缺 sessionId 报错、rev p1→p2 旧 cleanup 一次/旧 surface 惰性/新样式 `#222222`）、`multitarget.mjs`（S1/S2/S3 切换）与 `protocol.mjs` 通过；Flutter `cordis_native_standard_test.dart` 新增 graph rev 重载与 sessionId 双树隔离 2 项、`cordis_standard_slot_test.dart` 新增 sessionId 改绑 1 项，cordis 6 个文件共 40 项通过；`quickjs-smoke.mjs` 通过。证据：临时测试输出（本轮无设备专项截图） | 双会话隔离与版本切换代码、Node/Dart/Flutter 自动化通过；设备 UI 专项（真实双会话页面与版本切换图）待补 |
| 2026-12-20，P1-1（资源超限与权限拒绝），test1（Cuttlefish Android 15 arm64），APK SHA-256 `4c213752c14156017028994d0d9380a84120d9d5ea9173baf3b2bf9852b1a8c0`（GEEK `86c98ba839a95eac25a1f28424a15b84506e96ed7f68bd53f2c4e7d9dbb8abd8`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9；APK 内 `cordis-native.js` `bf11e689…`、`libdsh_cordis_qjs.so` `92a93fad…`、`libapp.so` `7fef0a25…`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、临时限制探针 `dsh-geek-limit-probe@0.1.0`（归档 SHA-256 `d8a6406ceeb4b4490861eb03167cdf12e9dbdaab6983df8f3b7921be9e9eee1`，`settings.section` occupant `limit-probe`，按钮 `RUN_LOOP`/`RUN_ALLOC`/`BAD_FETCH`） | Geek 隔离 QuickJS：`CordisIsolatedService` + 两条管道；`quickjs_engine.c` 调用超时 3 秒（宽限 500ms、连续 6 次 strikes 后 `_exit(124)`），宿主 C 在 `JS_Call` 返回后按 `timed_out` 发布带 `surface/generation/engineEpoch` 的 `timeout`；runtime fetch 桥仅允许根相对 Host 路由；Dart `timeout`/`slotError` 粘性错误，`CordisStandardSlot` 显示“界面显示出错/重试” | 设备：`adb install -r` 成功；`clientState active ok=true entries=[dsh-geek-limit-probe:active,dsh-persona-dafeiyu:active]`；点 `RUN_LOOP` 后 7 秒 logcat `cordis-native: timeout reason=cordis-native: script call timed out surface=settings.section epoch=1/1 generation=1/1 active=true`，UI dump 显示“界面显示出错 / cordis-native: script call timed out”与“重试”，app pid `5057` 与隔离服务 pid `5344` 存活，点“重试”恢复 `LIMIT_PROBE_OK:ready` 与人设页内容；点 `RUN_ALLOC` 后 7 秒 logcat `cordis-native: slotError surface=settings.section error=out of memory`，UI 显示“界面显示出错 / out of memory”与“重试”，重试恢复 ready；点 `BAD_FETCH` 后 UI `LIMIT_PROBE_OK:FETCH_DENIED:cordis-native fetch: only root-relative Host routes are supported`；`pluginManager/removeBundle` 返回 `application:applied`，logcat 回到 `clientState active ok=true entries=[dsh-persona-dafeiyu:active]`。修复记录：首版 C 只在 `JS_IsException(result)` 时上报超时，而 QuickJS async 函数把不可捕获中断转为 rejected promise、`JS_Call` 正常返回，设备上仅见 `call_global timeout` 无错误提示；改为按 `timed_out` 无条件发布宿主侧 `timeout`。另将 `slotError` 改为粘性，避免处理器抛错前排队的 React `slotOps` 在错误后被应用并清掉错误。测试：Flutter cordis 6 文件 40 项、`new_seams_test.dart` 19 项、`standard.mjs`/`multitarget.mjs`/`protocol.mjs`/`quickjs-smoke.mjs` 通过；`dart analyze` 仅余既有信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-019h-timeout.xml`、`ui-019h-oom.xml`、`ui-019h-fetch.xml`、`ui-019h-ready.xml`、`ui-019h-removed.xml`、`logcat-019h-limit.txt`（临时）；验证后已通过 `removeBundle` 移除探针 | P1-1 资源超限/权限拒绝设备验证通过（超时/堆上限均有可见错误并可重试恢复，越权 fetch 被拒，worker/宿主存活；临时探针已清理）；剩余 P1-2 设备双会话/版本切换 UI 与无障碍等专项 |
| 2026-12-20，P1-2（无障碍、焦点、配置更新与重复挂载），test1（Cuttlefish Android 15 arm64），APK SHA-256 `e4e0b46487668dd3cec3b660bf7e6c594b8f0078530406ab0fed70a77c6781fb`（GEEK `1390479aec2ef81ce8141bec28b41f73c3cc744dd601cbce7c042682b686de54`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9；`libapp.so` `395e4501884b2b47e969f29d58f97b4e6fa51458b1eb2e4cad3cac14ab18524c`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、临时无障碍探针 `dsh-geek-a11y-probe@0.1.0`（归档 SHA-256 `69ef408cad6cd5daf5fea720fc12b276b7f93acac45c919a1c2ca98fb85333cd`，按钮/标题/输入框/复选框/下拉带 `aria-label` 或 `role`，隐藏子树 `aria-hidden`，状态区 `role=status`；旧 limit-probe 已卸载） | Geek 标准 Client 原生渲染与官方插槽：`aria-label`/`role`/`aria-hidden`/`aria-live` 映射到 Flutter Semantics；`_NativeTextField` FocusNode 上报 focus/blur；启动图条目的 `config` 经官方 `SyncedConfig` 传给 `apply(ctx, config)` | 设备：`adb install -r` 成功；`clientState active ok=true entries=[dsh-geek-a11y-probe:active,dsh-persona-dafeiyu:active]`；UI dump 可见按钮 `探针操作按钮`（bounds 修正为 `[32,412][688,484]`）、标题 `探针标题&#10;A11Y_PROBE`、输入框 `hint=探针输入框&#10;输入文本`、复选框 `探针复选框` 且 `checked=true`、下拉 `探针下拉&#10;中文`，`SECRET_HIDDEN` 不出现在任何语义节点（`aria-hidden` 生效）。交互：点按钮后 `A11Y_STATUS:toggled|focus:none|value:|checked:true|lang:zh`；点输入框后 `focus:input`；点复选框后 `checked:false`；打开下拉并选 `English` 后状态 `focus:blur|checked:false|lang:en`、下拉显示 `探针下拉&#10;English`；`removeBundle` 后 `clientState active ok=true entries=[dsh-persona-dafeiyu:active]`。修复：按钮加 `container:true` 与 `excludeSemantics:true` 后语义节点 bounds 从整页收敛到按钮；`MergeSemantics` 合并标签后输入框标签在 Android 映射为 `hint`（不再丢失 aria-label）。测试：Flutter cordis 6 文件 41 项 + `new_seams_test.dart` 19 项通过；`node standard.mjs`（新增 config `cfg-one`→`cfg-two` 与 3 轮 `slotRelease`/重挂载 cleanup 精确计数）、`multitarget.mjs`、`protocol.mjs`、`quickjs-smoke.mjs` 通过；`dart analyze` 仅余既有 `material.dart` 信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-019j-a11y-page.xml`、`ui-019j-a11y-toggle.xml`、`ui-019j-a11y-focus.xml`、`ui-019j-a11y-check.xml`、`ui-019j-a11y-blur.xml`、`logcat-019j-a11y.txt`（临时）；验证后已清理临时探针 | P1-2 无障碍/焦点/配置更新/重复释放自动化与设备验证通过；剩余真实双会话/版本切换 UI 设备专项与清单勾选 |
| 2026-12-20，P1-2（真实双会话/版本切换 UI 设备专项与原生渲染修复），test1（Cuttlefish Android 15 arm64），APK SHA-256 `f88548a24a3bd325be0660302f8990e4060d2bda0c1571af65f8cba4c5a02dcd`（GEEK `27e6310ec44f80441adf37a0bc1d14d65626d0407ff94c94b517d57549cd5e06`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9；`libapp.so` `b0a11e43a900169def1b1e3aefcd2c970dc9cf3ba0797517c930b8ddeebde69e`；`app.dill` `79b5b6d1881f3a58b48341a3f3aa921e47f1b7b0595bc7c6448a83e2970eecfd`；`rk-full-src.tar.gz` `dfd8f19b4e6cfba3bba91a0b4825651a2c3480b30c3c553b91aa5e3109bebd48`） | B `dsh-persona-dafeiyu@0.9.0`（归档摘要同 P0-3）、临时会话/版本探针 `dsh-geek-session-probe@0.1.0`（SHA-256 `57ca1121c3607845da3607c7c349e7e4ed603c4634b5281be55a4ff93dfb4e8a`，V1 深蓝 `#112233`）与 `0.1.1`（SHA-256 `852d6afae18f80ab731049c492592c5a5561121e1b53c74df3cafa75688d29b2`，V2 深绿 `#223311`、按钮 `#cc6633`）；注册 `conversation.composer.dock`（`session-probe`）与 `conversation.hero.options`（`session-probe-hero`），文本 `SESSION_PROBE:Vx&#124;dock&#124;sid:<id>&#124;count:N&#124;cleanup:N`，按钮 `aria-label=SESSION_PROBE_INC_dock`，cleanup 存 `globalThis.__sessionProbeCleanup_*`；验证后已移除探针 | 聊天页按会话挂载官方 session 插槽：`Slots.composerDock` 在 `!readOnly && sessionId != null` 时、`Slots.heroOptions` 在 `sessionId != null` 的空会话区挂载，`surface=cordisSessionSurface(slot, sessionId)` 为 `slot:sessionId`；原生渲染器修复 `clipBehavior` 无 decoration 断言、按钮整宽/居中与 flex 行文本不收缩；`releaseStandardSurface` 不再 notifyListeners；官方 `pluginManager/*` 与标准 Client 路径保持不变 | 设备（最终 APK `f88548a2…`）：`adb install -r` 后启动引擎，B 启用且探针 0.1.0 active；`ui-r8`/`ui-r14` 显示 `SESSION_PROBE:V1&#124;dock&#124;sid:session-76544089-2427-4fb0-8d36-14c9facf82f2&#124;count:0&#124;cleanup:1` 与 B 的 `大肥鱼`/`全局`/`会话` 同排渲染，聊天页不再出现灰屏 ErrorWidget（修复前 B 激活时 `clipBehavior` 断言抛错，渲染为 0xF0C0C0C0 灰块）。点对话列表切到 `session-400969b5-b178-4317-89c9-e330b67c9842` 得 `sid:session-400969b5…&#124;cleanup:2`，再切回 `session-76544089…&#124;cleanup:3`，证明会话槽 surface 隔离与卸载 cleanup。通过 `pluginManager/installBundle` 传 `file:/data/local/tmp/dsh-geek-session-probe-0.1.1.tgz`，pnpm 从 0.1.0 升到 0.1.1（`application:applied`），但未重启引擎时 Host 启动图仍返回旧 rev `8da2f130e5b7` 与 V1 资源，UI 仍为 V1；重启 App/引擎后启动图刷新，UI 显示 `SESSION_PROBE:V2&#124;dock&#124;sid:session-76544089-2427-4fb0-8d36-14c9facf82f2&#124;count:0&#124;cleanup:0`，截图 `screen-r20-v2.png` 确认深绿卡片与橙色 INC 按钮完整可见（修复 flex 收缩前按钮被裁出屏幕，`screen-r19-v2.png`）；点 INC 得 `count:1`，切到 `session-400969b5…` 得 `SESSION_PROBE:V2&#124;…&#124;count:0&#124;cleanup:1`，切回 V2 同 sid 重建。验证后 `removeBundle` 返回 `application:applied`，UI 仅余 B dock（`大肥鱼`/`全局`/`会话`），B 保持启用。测试：Flutter cordis 6 文件 + `new_seams_test.dart` + `chat_screen_test.dart` 共 96 项通过（新增 `cordis_standard_slot_test.dart` 双会话隔离与 flex 行文本收缩 2 项，`cordis_session_slots_test.dart` 聊天页会话 dock 切换 1 项）；`dart analyze` 相关文件仅余既有 `material.dart` 信息级 lint。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-r8.xml`、`ui-r14.xml`、`ui-r20.xml`、`ui-r21.xml`、`ui-r22.xml`、`ui-r23.xml`、`screen-r20-v2.png`、`screen-r19-v2.png`、`t-final-suite.log`（临时）；`boot-dump.mjs`/`asset-dump2.mjs` 确认重启前启动图 rev 与 V1 资源 | 真实双会话与版本切换 UI 设备专项通过（双会话按 sid 隔离且 cleanup 递增、V1→V2 升级后重启引擎显示 V2 样式并可交互、探针已清理、B 原生 dock 正常）；残留限制：真实 Host 安装新版本后不重启引擎时启动图/客户端资源仍为旧版，需重启引擎才能看到 V2（非本客户端跳过刷新）；最终 APK 保留在 test1 |
| 2026-12-20，P1-3（覆盖更新后旧实例不可交互与失败恢复），test1（Cuttlefish Android 15 arm64），APK SHA-256 `82f62a8a9267989a531ecb983f0f6e031d67d0276095623d92fb6abd17fc2330`（GEEK `f7db66e1c1f60c33b07ca9aebc3fa8e45cc79729f9b46b72441323e5fcc4fb3f`；MERGED `5260bbc5947513222fa89d5efa7a407a610965215397358a9462f935799b0e10`，versionCode 79 / versionName 0.1.9；`app.dill` `5e9829ba076dce11c5418e4a60fa342b532169ddfa81c239eff55c4eb0bba407`；`libapp.so` `ae9be299f949bb5af0304cb92f8342b0cf54d79e54f0c226eb11edd161222f8f`；g98 全量构建 364s：kernel+AOT/prep 253s、assemble 58s、single-apk 53s） | 市场插件 `local-tone@0.1.0→0.1.1`（npm registry，归档 `local-tone-0.1.0.tgz` / `0.1.1.tgz`，unpackedSize 9831）；沿用 `dsh-persona-dafeiyu@0.9.0`、`dsh-geek-session-probe@0.1.2`（V3 `#332211`，启动图 rev `c3be957b8f7c`）作原生客户端观察；验证后已 `removeBundle` 清理 `local-tone` 与 probe，最终 boot graph rev `e9e7161b6b28`、probes `[]` | App 侧 `CordisRestartGate`（`cordis_restart_gate.dart`）：`plugin_install_queue.dart` 在本地更新成功且需重启时按 generation/连接标记当前 client 过期；`cordisStandardSelectionProvider` 对过期连接返回空标准包列表，卸载旧标准 Client，直到连接变化（重启引擎）才恢复；`needsRestartAfter` 对 `updateTo != null` 的 `applied` 回执视为需重启 | 本机自动化（`--concurrency=1` 串行）：`plugin_update_stale_test.dart` 3 项（成功置 gate/换连接清除、失败+restore 不置 gate、空选择抑制与恢复）、`plugin_update_consent_owner_test.dart`+`plugins_screen_test.dart` 34 项、`cordis_native_standard_test.dart`+`cordis_standard_slot_test.dart` 18 项、`plugin_install_result_owner_test.dart`+`plugin_restart_failure_test.dart` 10 项全部通过；改动 5 文件 `flutter analyze` 无问题。设备：`adb install -r` 成功；市场安装 0.1.0 后已安装页显示“有更新”，详情→市场页“更新到 0.1.1”→确认→“需要重启引擎”；点“稍后”后聊天页 `SESSION_PROBE` 与 `大肥鱼` 均消失，logcat 23:51:37 `clientState idle ok=false entries=[] slots=[]`、随后 `clientState stale ... error=stale:client unload`；点“重启引擎”后 logcat 23:55:36 `clientState active ok=true entries=[dsh-geek-session-probe:active,dsh-persona-dafeiyu:active]`，聊天页恢复 `SESSION_PROBE:V3` 与 `大肥鱼`；随后清理两插件并再重启，23:57:17 仅 `dsh-persona-dafeiyu:active`，boot graph `e9e7161b6b28`。证据：`/data/data/com.termux/files/usr/tmp/opencode/ui-p13-25.xml`、`ui-p13-31.xml`、`p13-sheet.png`、`p13-sheet2.png`、`p13-hashes-log.txt`、`t-p13-update.log`、`t-p13-cordis.log`、`t-p13-owner.log`、`analyze-p13.log`（临时） | P1-3 通过：覆盖更新成功后旧标准 Client 立即不可交互，重启后新连接恢复；失败保留旧版与恢复语义由自动化覆盖；test1 已恢复仅 B 原生活跃的干净状态；下一步 P2 按真实插件需求扩展插槽与组件覆盖 |
