# DSH Geek：升级到 DSH 0.3.0-rc.4 后原生渲染 Cordis 插件

状态：设计方案；第一阶段（rc.4 引擎升级及问题一、二）已在 0.1.7 接入，第二阶段原生渲染器尚未实现。原现状基线为 Geek `v0.1.6`，目标基线为官方 [DSH `dsh-v0.3.0-rc.4`](https://github.com/deepseek-ai/deepseek-harness/tree/22a53e17f6b4c38096bfa655da76c46f2f9887b3)。

**先完成 rc.4 升级并修复以下两项兼容问题，再单独开发原生渲染器。** 第一阶段仍用官方 Web 客户端验证插件行为；第二阶段用同一份未经修改的插件代码对照原生实现。不要在升级时同时更换渲染后端，否则难以定位回归。

**插件契约只认官方 DSH。** 插件继续使用 `apply(ctx)`、`ctx.slots`、React、`styles.insert` 和 `host.call` 等官方接口。不要求添加 `dshGo`、`dshGeek`、专用 SDK、JSON 视图或第二份插件入口。市场来源和 `adapted` 标记不决定一个组件能否原生渲染。

## 1. Geek 0.1.6 的两个问题

### 问题一：后端与前端插槽目录版本不一致（已确认）

Geek `v0.1.6` 的 [APK 装配脚本](../single-apk/build.py) 检查 `dsh-termux 0.3.0-rc.2-termux.7` 和 `@deepseek-ai/dsh 0.3.0-rc.2`。但 [前端基线](../export/upstream-revision) 为 `e8152835`，其 [slot_catalog.dart](https://github.com/ccch1mneyyy/dsh-Go/blob/e8152835587945187132c871dc98ba1af8227a06/app/lib/plugins/seams/slot_catalog.dart#L1-L16) 仍声明 `0.2.2-rc.1`。Geek 发布补丁改了本地面板名称，未升级这份目录。

| 基线 | 官方插槽数 | 类型 |
| --- | ---: | --- |
| Geek 0.1.6 前端目录 `0.2.2-rc.1` | 109 | `single`、`list`、`keyed`、`chain` |
| [官方 `0.3.0-rc.2` 目录](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.2/packages/extensions/cordis-client-runner/src/client/slot-catalog.ts) | 151 | 新增 `hoc` 类型 |
| [官方 `0.3.0-rc.4` 目录](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/slot-catalog.ts) | 152 | `single` 53、`list` 60、`keyed` 31、`chain` 5、`hoc` 3 |

数字只统计官方目录唯一键，不含 Geek 自有展示位置。逐键比较 rc.2 与 rc.4，新增的是 `app-cast.overlay`，没有删除键。它由 `shell.overlay` 中的 `app-cast` 条目声明，并非始终可用。**目录有 152 个键，不等于运行时挂载了 152 个插槽，更不等于支持了 152 种原生界面。**

影响：旧目录无法正确描述新位置和 `hoc` 的包裹语义。即使宿主运行正常，App 也可能没有对应入口，或只能提示在网页版打开。

修复：直接按 rc.4 更新目录和测试夹具，不中途锁定 rc.2。按键比对 `kind`、`scope`、`declaredBy`、`replaceRisk`，另核对实际接入位置的 `ownerProps`、`slotInject`、`hookContext`。把官方元数据与 Geek 的展示策略分开；未知位置不得默认替换原生界面。

### 问题二：动态 Cordis 交互区可能匹配不到插件（源码差异已确认，真机待复现）

rc.4 [运行时](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/runtime.ts#L155-L158) 使用 `dyn/{pluginId}` 作为动态模块名。[注册守卫](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/guard.ts#L119-L124) 把 `tool.view.cordis` 的 `key: 'self'` 改写为 `{pluginId}.{packageId}`。

以 `pluginId = p1`、`packageId = v2` 为例：

| 字段 | 正确值 | 用途 |
| --- | --- | --- |
| `slot` | `tool.view.cordis` | 运行卡片中的业务交互区 |
| `occupant.package` | `dyn/p1` | 模块所有者 |
| `occupant.cell` | `p1.v2` | 插件与包版本的复合键 |
| `pluginRunId` | 当前运行实例 ID | 验证回调目标，不属于 `cell` |

Geek 的[旧匹配逻辑](https://github.com/ccch1mneyyy/dsh-Go/blob/e8152835587945187132c871dc98ba1af8227a06/app/lib/plugins/seams/adapters/cordis_adapter.dart#L39-L44)只把 `package` 或 `cell` 与裸 ID 比较。如果桥接原样报告上表的值，列表能看到 `p1`，详情却可能找不到交互区。当前未采集发布版设备的实际占用记录，不能据此断言所有缺失界面都由它引起。

修复与复现：

1. 在已启用动态 Cordis 的测试主机上运行一个注册 `key: 'self'` 的官方插件。核对官方 Web 卡片、宿主 `inventory`、浏览器上报的占用记录及 Flutter 的 `SeatRequest`。只记录脱敏标识，不保存插件源码、凭据或会话内容。
2. 在 `app/lib/plugins/seams/adapters/cordis_adapter.dart` 中，对动态格式同时校验模块所有者和复合键。用已知 ID 构造完整字符串比较，不按 `.` 拆分；不允许不一致的动态记录退回裸 ID 匹配。仅对确认仍使用裸 ID 的旧来源保留旧规则。可参考 [DSH Go 的匹配修复](https://github.com/ccch1mneyyy/dsh-Go/blob/82dd2e670ec953761d0c56f212c74d601ac08cba/app/lib/plugins/seams/adapters/cordis_adapter.dart#L39-L46)。
3. 区分“属于这个插件”和“此刻允许交互”。前者可识别历史包；后者还必须确认主机、会话、活动包与 `pluginRunId`，并遵守[官方运行卡片的替代规则](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/ui-cordis/src/client/CordisRunRow.tsx#L53-L127)。旧卡片不能调用新实例。
4. 覆盖正确组合、错误所有者、错误包、含点 ID、同包重跑、两个会话、卸载后迟到事件。若占用表里根本没有该条目，先查客户端是否已加载、父插槽是否存在、桥接是否上报；改匹配器不能解决这些情况。

## 2. 第一阶段：先交付可验证的 rc.4 基线

本阶段不引入第二套 JS 运行时，不替换现有 Flutter 主界面，也不新增插件协议。

| 工作项 | 修改或检查位置 | 通过条件 |
| --- | --- | --- |
| 引擎升级 | `single-apk/build.py`、`single-apk/provision/`、引擎载荷与校验值 | 全新安装和从 0.1.6 覆盖升级后，实际运行的 `@deepseek-ai/dsh` 均为 `0.3.0-rc.4`；Termux 包版本以真实产物为准 |
| 官方接口核对 | `single-apk/native-rpc/`、`packages/dsh_client/lib/src/cordis_api.dart` | 对照 rc.4 的 API 签名、传输可用性、事件与错误返回；当前连接不支持时明确提示，不绕过权限 |
| 插槽目录 | `app/lib/plugins/seams/slot_catalog.dart`、`app/test/plugins/seams/fixtures/` | 从官方标签提取并逐键校验 152 个官方条目；单独统计本地条目，验证五种类型和三种作用域 |
| 交互区定位 | `cordis_adapter.dart`、`seat_planner.dart`、`app/lib/ui/plugins/seats/cordis_island_seat.dart` | 复合身份测试通过，当前实例可交互，旧实例和错误归属被拒绝 |
| Web 行为基准 | `app/assets/islands/`、`app/lib/ui/plugins/islands/`、官方完整 Web 页面 | 同一测试插件可在官方 Web 正常运行；检查现有网页岛定位、失败提示及回到完整 Web 的路径 |

前端路径相对导出的 `dsh-geek/`。按 [BUILDING.md](../BUILDING.md) 更新导出清单与补丁，验证从固定基线能还原前端。不要只改版本字符串或直接修改 APK 内的生成文件。

**阶段出口：** 在同一台 Android 真机保存可复现的 rc.4 行为和性能基线。先验证插件开关关闭时不会运行；再启用并验证授权、拒绝、运行、更新、停止、删除、断线重连。升级有独立的可回退构建后，再进入第二阶段。

## 3. 第二阶段：原生渲染架构

### 3.1 复用什么，替换什么

官方 [SlotRenderer](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-slots/src/client/renderer.ts#L267-L276) 的 `renderRoot()` 仍返回 `ReactNode`。[插槽组合](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-renderer/src/client/scoped-slots.tsx#L1397-L1538) 负责选组件、注入参数和组合子树；[网页挂载](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/client/ui-renderer/src/client/renderer.ts) 才依赖 React DOM、文档和样式表。只换 `slots.install()` 不会把 React 元素变成 Flutter Widget。

建议保留官方插件执行、注册和 React 状态语义，在 React 宿主组件层实现 Flutter 渲染后端。首个技术验证只处理动态插件的 `tool.view.cordis`，不加载整个 Web 外壳，也不假设有一个可以独立调用的全局子插槽入口。

```text
DSH 0.3.0-rc.4 Host（唯一的插件宿主与授权状态来源）
             │ 官方 dynamicCordisRunner RPC / 事件
             ▼
Geek 连接与运行协调层（会话、授权、实例、错误、回收）
             │ 限定到本次运行的能力
             ▼
隔离的 JS 客户端执行环境
  官方 Cordis Loader / Guard / Slot 注册与依赖
  未修改的插件 Client Code + React / Hooks / Context
  官方插槽组合与受支持的父组件、会话服务
             │ React 元素树
             ▼
React 自定义渲染后端（与官方 React 版本匹配的 reconciler）
             │ 每次提交批量传递节点差异；反向传递事件
             ▼
Flutter 原生组件、布局、输入、滚动、无障碍
```

节点差异只是 App 内部的渲染实现，类似渲染器内部的函数调用。它不写入插件包、不发给 DSH Host、不向作者公开；插件不生成这些指令，也不需要知道 Flutter 的存在。

### 3.2 先打通一张真实的运行卡片

1. **接入官方运行流程。** 以 [Client Runner](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/index.ts#L181-L307) 和 [Orchestrator](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/orchestrator.ts#L333-L436) 为准。优先复用官方编排逻辑，Dart 负责传输和原生确认界面，不让 Dart 与 JS 分别执行一遍启动流程。
2. **按来源处理授权与完成通知。** 区分 `cordis/request-run` 和用户从面板直接启动。遵守 `runHostHalf` 的结果；没有客户端代码时不创建渲染环境。需要客户端时按活动实例调用 `getClientCode`，加载后按请求路径使用 `resolveRequestRun` 或 `settleUserRun`。拒绝、加载失败和等待依赖必须如实上报，不能因为已显示卡片就报告成功。
3. **准备真实的插槽父级。** 官方 [`ui-cordis`](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/ui-cordis/src/client/index.ts#L124-L136) 在 `tool.call.toolview` 的 `cordis_run` 条目下声明 `tool.view.cordis`。在隔离验证环境中建立对应的父级声明、会话绑定和 `ownerProps`，通过父级获得的 `renderSlot` 渲染子树。复用官方注册规则，不能只按名称扫描组件后直接调用函数。若无法在不加载 Web 外壳的情况下提供所需上下文，先保留 Web 路径。
4. **运行原始插件。** 使用与 rc.4 一致的 [evaluator](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/evaluator.ts#L159-L209) 和 guard 语义，保留 `apply`、依赖注入、生命周期和卸载。React 与 Hooks 必须来自同一份运行时。插件的 `host.call(method, args)` 由受信任的协调层绑定 `pluginId` 与 `pluginRunId` 后转到官方 `invoke`，不允许插件自行指定别的实例。
5. **原生绘制并回传事件。** React 仍执行函数组件、状态更新和副作用。自定义宿主把最终基础元素提交给 Flutter；Flutter 事件按实例和节点定位 JS 回调。一次点击只调用一次原插件处理器；异步返回前如已重跑或切换主机，丢弃旧结果。
6. **撤销与卸载。** 处理 `cordis/dynamic-retract`、升级替换、断连、停止和进程异常；按运行实例卸载 React 根、Cordis effect、订阅、计时器、样式和事件句柄。滚动出屏只回收展示资源，不等同于停止宿主插件。重连先和 `inventory` 对账，不自动重放有副作用的操作。

### 3.3 原生组件和样式的首批支持范围

| 官方插件使用的能力 | Flutter 实现边界 |
| --- | --- |
| `div`、`span`、文本、简单列表 | 映射为容器、富文本和布局组件；保留子节点顺序与 React key 对应的状态 |
| `button`、`input`、`textarea` | 原生按钮、输入控件、焦点与语义标签；验证受控值、中文输入法合成、禁用态、事件顺序 |
| 内联样式、`styles.insert` | 首批支持明确的布局、间距、颜色、圆角和字号子集；实现包级作用域及卸载清理。官方 [样式插入](https://github.com/deepseek-ai/deepseek-harness/blob/dsh-v0.3.0-rc.4/packages/extensions/cordis-client-runner/src/client/evaluator.ts#L77-L95) 直接访问 `document`，必须在宿主侧替换该实现 |
| `useState`、`useEffect`、Context、订阅 | 保留在 React 中，Flutter 不复制业务状态；对照官方检查挂载、更新和清理次数 |
| `ref` 测量、任意 DOM、复杂选择器、Portal、Canvas、WebGL | 未验证前不声明支持。依赖这些能力的展示入口使用官方 Web，不返回伪造的 DOM 或假成功 |

不要把每个 `div` 一律转换为 `Column`，也不要把 HTML 事件简化为一个 `onTap`。布局和事件语义不一致时，能看到页面不代表插件可用。

### 3.4 插槽扩展顺序

| 顺序 | 目标 | 验证重点 |
| --- | --- | --- |
| 1 | 动态 `tool.view.cordis` | 有效父级、复合键、运行 ID、同一会话最新卡片、交互与撤销 |
| 2 | `settings.section`、`plugins.bundle.config`、`plugins.row.config` | 保留现有官方 Schema 原生表单；对超出表单的自定义 React 交互单独验证，不重复显示 |
| 3 | `conversation.input.*`、`sidebar.footer.action`、会话页签 | 焦点、键盘、会话隔离、切换和列表排序 |
| 4 | 消息级、`chain`、`hoc`、浮层 | 选择器在 JS 中运行；保持包装顺序和 `children` 语义；不允许任意插件覆盖原生审批或权限界面 |
| 5 | 标准 npm 插件的 `dsh.client` | 单独接入官方 Web 启动清单、模块加载、依赖和资源解析；不能拿动态插件的 `getClientCode` 路径代替静态 Bundle 加载 |

`single`、`list`、`keyed` 的选择与排序也应由官方组合逻辑决定。`root`、`session`、`session-maybe` 分别验证全局、有会话和无当前会话场景。仅为原生已验证的位置增加入口，不全局取消 `seat_planner.dart` 对内置界面的过滤。

### 3.5 执行隔离、性能与回退

- **执行边界：** 第一版优先验证 Android 独立隔离进程中的 JS 引擎，按信任域隔离上下文。引擎选型先验证官方动态求值、React 调度、微任务、异常中断及内存上限。官方 guard 和 JS 上下文本身不等于安全沙箱。不得把插件放进有 Termux 文件、Shell、原始 RPC 或凭据访问权的进程直接执行。
- **跨进程传输：** 首先使用受限 IPC 按 React commit 批量发送变更。只交换可序列化值和短期事件句柄，附加运行代次与提交序号。Flutter 主线程不等待 JS；滚动、输入和原生动画不做逐帧跨进程往返。不要把 FFI 当成跨进程隔离机制。
- **故障处理：** 限制执行时间、内存、节点数和消息大小；阻塞、崩溃或持续超限时终止受影响的执行环境，保留原生聊天和错误提示。按官方接口区分加载、守卫、渲染失败。
- **回退单位：** 按完整交互区域选择一个执行方，不在同一棵 React 子树中任意混插 WebView。已知不支持时，在执行前选择现有网页岛或完整 Web。运行中失败则先停止该客户端实例的回调并核对宿主状态，明确提示用户在 Web 打开；禁止静默重跑、重复审批或重复执行宿主副作用。无 Web 的连接提供原始输出和原因。

## 4. 最小验证与继续投入的条件

使用同一台 Android arm64 设备、同一 rc.4 引擎、相同构建模式与插件源码。对照组是官方完整 Web 和 Geek 网页岛，实验组是 Flutter 原生路径。测试插件只使用官方接口，不为通过测试引入 Geek 分支。

| 用例 | 需要观察的结果 |
| --- | --- |
| 计数器：`useState`、按钮、样式 | 点击一次增加一次；局部更新不重建整页，原生路径不创建 WebView |
| 表单：中文输入、`host.call`、异步错误 | 输入法不丢字，提交参数和结果与官方一致；错误可见，不重复调用 |
| 依赖与生命周期：`useEffect`、订阅、计时器 | 重跑、停止、撤销后旧回调失效；重复打开关闭后活动句柄不持续增长 |
| 归属：两个会话、同插件多版本、过期请求 | 只有正确会话和当前实例可交互，旧卡片不控制新实例 |
| 不支持能力、拒绝授权、崩溃 | 明确回退或提示；不自动重试敏感操作，不影响其他会话 |

性能实测记录冷启动到首次可交互时间、热重开时间、点击到下一帧延迟、滚动慢帧比例、进程总 PSS 增量和关闭后的内存变化。统计 App、JS 进程及 WebView 渲染进程，扣除同一空闲基线；分开报告冷、热场景的中位数与 P95。历史模拟器数据不能代替 rc.4 真机数据。

**继续条件：** 未修改的插件能完成“授权、加载、显示、交互、停止”全链路，原生路径无需隐藏 WebView 来发现插件或提供运行时，旧实例无越权回调，且实测性能相对网页岛有明确收益。若必须常驻完整浏览器、需要插件改写为专用协议，或无法可靠隔离插件执行，则暂停扩大覆盖范围，保留已验证的官方 Web 路径。
