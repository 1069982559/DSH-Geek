# DSH Geek 插件渲染技术可行性调研记录（WebF、Kraken、RFW）

**结论先行：三项均不直接替换现有通用适配主线。** 当前保留 `QuickJS 隔离进程 → React Reconciler → HostOps → Flutter 原生渲染器`；WebF 仅在隔离、权限、许可和 DSH 桥接四项另行验证通过后，作为浏览器能力缺失区域的受控试点候选，不占本轮主线；Kraken 只读源码参考；RFW 不替换现有 Flutter 渲染器。

- **调研范围：** 是否能用于未经修改的 DSH 插件的通用适配，而非能否做一个独立网页 Demo。
- **基线：** Geek 提交 `3926d08`，DSH `0.3.0-rc.4`，本机 Flutter `3.50.1` / Dart `3.14.0`，Android arm64。
- **证据级别：** 发布归档、包内源码、版本元数据和本机现有实现核对。**未构建候选 APK，未做 Flutter 集成或设备运行验证**；WebF 的 iframe/WebGL、资源限制、Cordis 桥接等需原型证明，不能据静态符号判定可用。
- **定位：** 本文件是首轮筛选结果，不是 §4 设备验收记录，也不构成许可证法律意见。

## 1. 可复核输入

归档从 pub.dev 版本元数据给出的地址下载到 `/data/data/com.termux/files/usr/tmp/opencode/render-research/`，下载后 SHA-256 均与元数据一致并已解包。

| 技术 | 版本与元数据 | 归档 SHA-256（实测一致） | 包内许可声明 | 与现有工程的关系 |
| --- | --- | --- | --- | --- |
| WebF | [`0.24.27`](https://pub.dev/api/packages/webf/versions/0.24.27) | `783b528a14309a8d6efbf3ce62ddbd18406aa296bb55a4e1f9fc0d3433ca4618` | `pubspec.yaml` 声明 `GPL-3.0-only`；LICENSE 为 GPLv3 加需订阅的 OpenWebF Enterprise Exception | Dart `>=3.0.0 <4.0.0`、Flutter `>=3.27.0`，版本范围上可能兼容；未做构建 |
| Kraken | [`0.11.0`](https://pub.dev/api/packages/kraken/versions/0.11.0) | `e5b4cfa2439cbfe538aefbad6200732eb247e8738ddfd4b006d02ce5411aa38f` | Apache-2.0 | Dart `>=2.15.0 <3.0.0`、Flutter `>=2.5.0`，与 Dart 3.14.0 直接冲突 |
| RFW | [`2.0.0`](https://pub.dev/api/packages/rfw/versions/2.0.0) | `5e82ce64039a70de2c2db1381a055da8c1fdf45cc0069823797720f7847a281e` | BSD-3-Clause | Dart `^3.12.0`、Flutter `>=3.44.0`，版本范围满足；未做依赖解析或构建 |

许可方面：Geek 主应用 `dsh-geek/LICENSE` 为 AGPL-3.0。WebF 是 copyleft 依赖，且 Enterprise Exception 只适用于签约订阅者；开放源码分发下的义务、第三方声明和 APK 分发边界须发布负责人确认。**不能表述为“许可证已清”或“自动不兼容”。**

## 2. 现有 Geek 基线提供什么、缺什么

- `app/cordis_native/src/renderer.ts:37-44`：React 宿主只提交 7 种 HostOps（创建、文本、更新属性、更新文本、插子节点、移除、删除实例）。
- `renderer.ts:46-59`、`:319-327`：标签按白名单接受；`style`、`iframe` 被当作隐藏 `div` 处理，未知标签抛错；`dangerouslySetInnerHTML` 不支持（`:139-141`）。
- `renderer.ts:340-363`：节点上的 DOM 原生方法多数是空实现，`getBoundingClientRect()` 恒为零；插件如果直接操作 DOM 或量取布局，当前桥接无法满足。
- `app/lib/plugins/native/cordis/cordis_native_renderer.dart`（1990 行）：把这些 HostOps 转成 Flutter 控件，是现有原生界面实现。
- `app/cordis_native/src/standard.ts:1192-1214`：标准 Client 包按官方经典 bundle 执行，依赖 `window.__ModuleLoader__`；同一文件后段再把官方 Client 模块物化到 Cordis、React、ReactDOM shim、slot 注册和服务环境。这套 DSH 协议不是普通网页加载。
- 现有依赖已包含 `webview_flutter: ^4.14.1` / `webview_flutter_android: ^4.14.1`（`app/pubspec.yaml:48-49`），并有 `app/lib/ui/plugins/islands/` 局部 WebView 岛与回退实现。
- 主规范要求第三方 JS 留在 Android 隔离进程并受限通信（`docs/cordis-native-rendering.md` §3.5）；现有隔离进程仍有 3 秒调用超时、64 MB 堆、2 MB 栈和恢复机制。

因此当前主要缺口是 **DSH 服务/插槽注入、DOM/CSS 覆盖、Canvas 等浏览器能力以及复杂区域回退**，而不是 Flutter 缺少“能显示动态组件”的机制。

## 3. WebF：能力最接近，但不能直接当通用适配运行时

### 3.1 能提供的能力

- 包 README 声明：W3C/WHATWG 风格 DOM、事件捕获/冒泡、选择器、classList、自定义元素、MutationObserver；CSS Flexbox、定位、流式布局、变量、媒体查询；`fetch`、XHR、WebSocket、localStorage/sessionStorage、Canvas 2D、SVG；React/Vue 等前端框架。
- 包内有 `lib/src/html/canvas/`（Canvas 2D）、`dom/`、`css/`（含大量 CSS/布局测试）；预编译库导出或包含 `CanvasRenderingContext2D`、`MutationObserver`、`XMLHttpRequest`、`LocalStorage`、`HTMLIFrameElement` 等字符串/符号。
- 这些能力对 `dsh-claude-move`、`dsh-compact-manager` 等依赖 DOM 或 Canvas 的包有研究价值，但**字符串/符号不等于完整实现**。

### 3.2 不能直接用于通用适配的依据

1. **进程隔离不满足现有约束。** Dart 侧通过 `dart:ffi` 的 `DynamicLibrary.open('libwebf.so')` 加载引擎（`webf-src/lib/src/bridge/dynamic_library.dart:37-44`）；Android 插件在 Flutter 插件回调里 `System.loadLibrary("webf")`（`android/src/main/java/com/openwebf/webf/WebFPlugin.java:43-50`）；JS 线程和 Flutter UI 线程都在应用进程内，只有线程模型（`bridge/multiple_thread.dart:7-80`），没有 Android 独立进程。Android manifest 为空，无 service/isolatedProcess。直接接入会把不受信任第三方 JS 带回主进程，违反现有安全契约。
   - 预编译库确实含 `JS_SetMemoryLimit`、`JS_SetInterruptHandler` 符号，但归档 Dart API 未找到对外暴露的等价超时/内存/栈配置；即使存在原生能力，仍不能解决进程内崩溃和主进程隔离问题。若要把 WebF 放独立进程，需要重做引擎渲染/命令通道，不是包一层即可。
2. **默认网络、存储、Cookie、平台桥过宽。** 包内 `fetch` 直接走 Dio，`WebSocket`、`localStorage`/`sessionStorage`、Cookie、HTTP 缓存、`methodChannel` 自定义 API 都由 WebF 环境提供；per-controller 仅提供 Dio `httpClientAdapter` 等网络配置入口（`network_options.dart:10-62`），未见面向第三方插件的“仅 Host 根相对路由”默认白名单。要接 Geek 的受限 fetch/权限模型，需自建网络与存储策略、拦截资源加载并限制平台 API。
3. **不识别 DSH/Cordis 协议。** WebF 是网页运行时，不会自动创建官方 Cordis Context、`createClientModuleSystem`、slot registry、React 服务表、会话绑定、`pluginRunId`、guard/evaluator 审批或 Host RPC。原版 `lib/client.js` 不能在 WebF 中直接获得这些服务就完成通用适配；需要另做 Cordis-on-WebF 模块加载/服务/插槽桥，属于大型新桥接层。
4. **iframe、WebGL 与部分高级能力未证明。** 包说明列出 Canvas 2D/SVG，没有声明 WebGL 或 iframe；归档测试中未找到对应专项用例，Dart 侧也未核对到完整 iframe/WebGL 封装。二进制里的 `HTMLIFrameElement`/`webgl*` 字符串不能作为运行验证。因此不能据此替换现有 WebView 回退（现有回退仍覆盖 iframe/WebGL）。
5. **成本和许可。** arm64 `libwebf.so` 为 7,666,928 字节，归档约 81 MB，且引入较多 Flutter/Dart 依赖；GPL-3.0-only 的 copyleft 与 Enterprise Exception 需发布审查。当前 Geek 已是 AGPL-3.0，是否可直接组合须按分发方式确认，不应由包名或“都开源”判断。

### 3.3 判定

- **不能直接作为 DSH 插件通用适配运行时，也不建议本轮加入依赖或替换现有渲染器。**
- 仅在以下条件全部满足后，才值得做一个受控局部 Web 能力试点（例如经确认只缺 DOM/CSS/Canvas2D 的单一插件区域）：
  1. 许可与分发方式经负责人确认；
  2. 第三方 JS/引擎在 Android 独立进程或等效隔离边界中运行，且保持超时/内存/恢复能力；
  3. 网络、存储、平台桥按插件 allowlist 收口，不能绕过 Host 路由和权限；
  4. 完成 DSH bundle/模块/slot/服务桥接原型并在同一原包上对照；
  5. 对目标区域实测 iframe/Canvas/WebGL 中实际需要的能力。
  任一项不满足就停止该试点，不使用隐藏 WebView 或双引擎重放绕过。

## 4. Kraken：版本不可用，只保留源码参考

- `pubspec.yaml:6-8`：Dart `>=2.15.0 <3.0.0`，Flutter `>=2.5.0`；README 的 Flutter 版本表最高为 Flutter 2.8.1，且上游明确提示 Flutter 3.x 使用 WebF。
- Android `build.gradle` 仍是 Gradle 4.1/compileSdk 29 时代配置；Dart 侧同样通过 `KrakenDynamicLibrary.ref` 的 `DynamicLibrary.open` 在应用进程加载 `libkraken.so`（`lib/src/bridge/dynamic_library.dart:37-42`），JS 与 Flutter 共享进程和帧回调（`lib/src/bridge/bridge.dart:21-62`）。
- 代表文件 `android/jniLibs/arm64-v8a/libkraken.so` 约 1.1 MB、`libquickjs.so` 约 806 KB（2022 年归档）；许可 Apache-2.0 本身不构成障碍，**SDK/Flutter 兼容性和维护状态才是硬阻塞**。
- 与 WebF 共享/延续的引擎设计（CSS 解析、Flex 布局、UI 命令桥、事件分发）可作源码阅读材料，但直接依赖必须改 SDK 或 fork 旧引擎，失去通用适配意义。

**判定：排除直接依赖/直接集成；仅允许只读源码、借鉴已定位的算法或回归用例，不为个案移植旧引擎。**

## 5. RFW：版本可用，但解决不了实际缺口

- `pubspec.yaml:7-9`：Dart `^3.12.0`、Flutter `>=3.44.0`，当前工具链范围上兼容；许可 BSD-3-Clause。
- `lib/src/flutter/remote_widget.dart:19-98`：`RemoteWidget` 绑定 `Runtime`、`DynamicContent` 和 `onEvent`；`runtime.dart:184-260`：`LocalWidgetLibrary` 提供编译期注册的 Flutter Widget 构造器，`Runtime` 解析远程声明的 widget 库并构建 Widget 树。它没有 JS 引擎、DOM、CSSOM、布局引擎、Canvas 或 React/Cordis 宿主。
- 官方 README 明确限制：适合预置组件的动态界面描述，不适合自定义绘制、拖拽等需要创建新 Flutter 组件的界面；动态逻辑需另配 Dart/Wasm 等。
- 若用它承载 DSH HostOps：仍需把 7 种 HostOps 转换为 RFW 数据/库、为所有现有 DOM/CSS 子集写 `LocalWidgetLibrary`、把事件映射回现有句柄与代次校验，并把同一套布局/样式逻辑继续保留；**没有消除现有渲染器复杂度，反而增加第二套协议和转换层**，也不能运行原版 React/Cordis Client bundle 或补充 DOM/Canvas 能力。

**判定：不替换现有 HostOps/Flutter 渲染器，不作为通用适配依赖；仅可参考其本地组件注册、数据订阅和事件回调设计。**

## 6. 选型结果

| 技术 | 直接用于通用适配 | 本轮处置 | 保留的后续路径 |
| --- | --- | --- | --- |
| WebF | 否 | 不加入依赖、不替换主线；列入隔离/权限/桥接验证候选 | 仅在 §3.3 五项门槛通过后，做单一原包的受控局部 Web 能力试点 |
| Kraken | 否 | 排除依赖；只读源码参考 | 有明确可复现布局/事件差异时，借鉴对应算法，不移植整个引擎 |
| RFW | 否 | 不替换当前渲染器；不新增依赖 | 仅在证明可减少映射维护时参考其组件注册机制 |
| 现有主线 | 保留 | `QuickJS 隔离进程 → React Reconciler → HostOps → Flutter` | 继续补 Cordis 服务/插槽、DOM/CSS/Canvas 通用能力；不支持区域显式回退官方 Web/WebView |

**本轮不修改应用代码、不新增依赖、不构建 APK，不更新任何“已适配”进度。**

## 7. 若继续推进的唯一优先验证

先不做 WebF 全量集成。若要给 WebF 一次机会，按以下顺序做最小验证，约 50 分钟源码核对或独立实验环境原型，任何一项失败即停止：

1. 核对许可证与 APK 分发义务；
2. 用最小本地夹具验证 WebF 只能以独立隔离边界运行第三方 JS，且受控资源限制/崩溃恢复不弱于现有 QuickJS 服务；
3. 注入网络/存储/平台桥 allowlist，确认越权 URL、任意存储和平台方法不可达；
4. 把官方标准 Client 的模块加载/Cordis slot 服务桥接到一个真实插件（优先 D 或 C），对照同包交互次数与会话隔离；
5. 对目标能力实测 Canvas 2D、MutationObserver、iframe/WebGL（按实际样本选择），记录结果后再决定是否值得局部试点。

在上述证据出现前，结论保持：**WebF/Kraken/RFW 都不直接用于 DSH 插件通用适配。**

## 8. 附：Kraken 移植到 Dart 3.14 / Flutter 3.50 的探针结果

为回答“Kraken 能否升级到当前 SDK 后使用”，在仓库外复制 `kraken-src` 到 `/data/data/com.termux/files/usr/tmp/opencode/render-research/kraken-port-probe/`，仅将 `pubspec.yaml` 的约束改为 `sdk: ">=3.0.0 <4.0.0"`、`flutter: ">=3.27.0"`，使用现有 Flutter `3.50.1` / Dart `3.14.0` 执行：

```text
flutter pub get        # 成功解析（80 个依赖，connectivity 已 discontinued）
dart analyze lib       # 退出码 3
```

结果：`lib/` 共 195 个 Dart 文件、47,522 行；`dart analyze` 共 478 条问题，其中 **252 个 error，分布在 31 个文件**，其余为 warning/info。主要类别：

| 类别 | 数量/位置 | 性质 |
| --- | --- | --- |
| `text_control.dart` 文本编辑/选择 | 129 个 error（最大单点，约 830 行文件） | `TextEditingActionTarget`、文本编辑 Intent、`TextSelectionDelegate`、`TextInputClient`、`RenderEditable` 等 Flutter 3.50 API 已变化或移除；需要按新文本输入/IME/选区接口重写，不能只改类名 |
| Dart 3 类修饰符 | 20 个 error | 所有继承 FFI `Struct` 的类必须声明为 `base`/`final`/`sealed` |
| `Size` 名称冲突 | 43 个 error | `dart:ffi` 与 `dart:ui` 同名；需整理 import/hide，机械修改 |
| Flutter RenderObject 内部 API | `box_model.dart`、`flex.dart`、`flow.dart`、`replaced.dart`、`paragraph.dart`、`sliver_list.dart` 等 | `dropChild` 签名、ParentData、`AbstractNode`、`RenderObjectElement`、`ScrollMetrics`、`RenderSliverBoxChildManager` 等变化；触及自定义布局引擎核心 |
| 其余 API | `hashValues`、`DecoderCallback`/`ResizeImage.load`、`HttpClient`/`HttpClientRequest`、`EventSink`、`InspectorSerializationDelegate`、`PointerDeviceKind.trackpad` 等 | 分散修复；另有 `window` 弃用调用 71 处（当前多为 warning/info） |

原生/构建侧还需另行处理：

- 发布归档只有头文件和 2022-04-07 编译的 `.so`（NDK r21e，Android API 21），没有 C++ 引擎源码；但上游 GitHub [`openkraken/kraken`](https://github.com/openkraken/kraken) 有完整 `bridge/` C++ 源码、`bridge/third_party/quickjs` 等及 CMake 构建脚本（Apache-2.0）。主分支最后提交为 2022-07-27（`2f4f9716943cd68774d77b2bff612da44d0c8913`）；`feat/flutter-3` 分支最后提交为 2022-07-27 的 `migrate dart code from kraken to webf`，实际是迁往 WebF，不是当前 Flutter 3 的适配分支。`libkraken.so` 依赖 `libquickjs.so`、`libc++_shared.so`，重编前需先恢复旧构建链。
- `readelf -l` 显示三个 arm64 `.so` 的 LOAD 对齐均为 `0x1000`（4 KB），不是 16 KB；在 Android 15+/16 KB 页大小设备及商店要求下不能只依赖旧二进制，需要从上游 C++ 源码用新 NDK 重编。
- `android/build.gradle` 使用 Gradle 4.1、`jcenter()`、`compileSdkVersion 29`，`KrakenPlugin.java` 仍使用旧版 `PluginRegistry.Registrar`；Android 插件需按当前 Flutter embedding 更新。

**判断：** 语言层面没有“Dart 3 不可移植”的硬阻塞，机械类错误可以修；但这属于 fork 级维护：需要重写文本输入/选区桥接、迁移自研 RenderObject 到当前 Flutter API、重建原生 Android 库和构建配置，再做完整设备回归。粗略量级为编译打通至少数人周、可发布迁移按月计（非承诺）。即使完成，它仍是进程内引擎且不识别 DSH Cordis/slot/权限模型，不能跳过现有隔离和桥接问题；因此**对 DSH 通用适配不建议投入 Kraken 移植**。若要争取 W3C 渲染能力，优先评估已有维护中的 WebF 并在其隔离/许可门槛上做小范围验证。
