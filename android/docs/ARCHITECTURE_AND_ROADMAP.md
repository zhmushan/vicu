# Vicu Android 架构与演进路线图 (`ARCHITECTURE_AND_ROADMAP.md`)

> **结论前置**：Vicu Android 采用**克制的 6 模块 Gradle 骨架**（`:app` + 5 个 `:core:*` 库），在保持与 `starriv/vicu` iOS 端金融引擎、签名协议（`VICU-SIG-V1`）、双通道券商网关（`BrokerGateway`）和设计系统 1:1 语义对齐的前提下，严格隔离于 `android/` 目录并依托 `MODULE_MAP.yaml` 持续同步上游演进。

---

## 1. 核心架构与 6 模块依赖拓扑

避免过早按页面拆碎模块导致 Gradle 配置与编译膨胀，Phase 0~3A 统一维持以下 6 个清晰模块：

```
                     ┌─────────────────┐
                     │      :app       │  (Navigation, Feature Screens, OAuth Activity, strings.xml)
                     └────────┬────────┘
        ┌────────────┬────────┴────────┬────────────┐
        ▼            ▼                 ▼            ▼
┌──────────────┐ ┌────────┐     ┌────────────┐ ┌───────────┐
│ :core:charts │ │:core:  │     │ :core:     │ │ :core:    │
│ (Canvas OHLC)│ │design  │     │ network    │ │ storage   │
└──────┬───────┘ │system  │     │(Ktor/SIG)  │ │(Keystore/ │
       │         └───┬────┘     └─────┬──────┘ │ Room WAL) │
       └──────┬──────┘                │        └─────┬─────┘
              ▼                       ▼              ▼
        ┌─────────────────────────────────────────────────┐
        │                  :core:model                    │
        │  (BigDecimal, OrderDraft, FIFO P&L, Domain DTO) │
        └─────────────────────────────────────────────────┘
```

### 各模块职责边界
| 模块 | Namespace | 核心职责 | 允许依赖 |
|---|---|---|---|
| `:core:model` | `com.zhmushan.vicu.core.model` | 纯业务领域模型、`BigDecimal` 金融算术、小数本地化解析、FIFO 盈亏引擎、`OrderDraft` 校验规则 | Kotlin stdlib（无 Android UI 依赖） |
| `:core:designsystem` | `com.zhmushan.vicu.core.designsystem` | `VicuTheme` 色彩/间距/圆角令牌、`tnum` 排版、`VicuBrandMark`、无边框 `VicuCard`、受控 `VicuGlassPillBar`（Haze + 降级） | `:core:model`、Compose Foundation/Material3、Haze |
| `:core:storage` | `com.zhmushan.vicu.core.storage` | Android Keystore ECDSA P-256 硬件密钥托管、AES-GCM 加密会话/凭证存储、Room SQLite WAL 本地缓存 | `:core:model`、AndroidX Security/Room（Phase 1） |
| `:core:network` | `com.zhmushan.vicu.core.network` | `VICU-SIG-V1` 签名器、时钟偏移校正、`vicu-server` ConnectRPC/JSON 客户端、Alpaca REST/WebSocket 客户端、`BrokerGateway` 统一抽象 | `:core:model`、`:core:storage`、Ktor/OkHttp（Phase 1） |
| `:core:charts` | `com.zhmushan.vicu.core.charts` | Compose `Canvas` K 线 / 走势 / 期权到期收益图、降采样器、十字准星与方向仲裁手势覆盖层（保留左侧 24dp 边缘返回） | `:core:model`、`:core:designsystem`、Compose UI/Foundation |
| `:app` | `com.zhmushan.vicu` | 应用入口、`vicu://` OAuth 回调 `Intent` 路由、双语资源 (`strings.xml`)、各 Feature 页面与 ViewModel | 全部 5 个 `:core:*` 模块 |

---

## 2. Swift → Kotlin 1:1 完整目录与模块映射

| 上游 iOS 路径 | 上游职责 | Android 目标模块 & 包路径 | 同步策略 |
|---|---|---|---|
| `Models/**` (`OrderDraft.swift`, `Portfolio/`, `Orders/`, `Markets/`, `Credentials/`, `Caching/`) | 订单草稿、组合状态、语言/外观、环境枚举 | `:core:model` (`com.zhmushan.vicu.core.model.*`) | 协议与校验规则 1:1 移植，全部金额改用 `BigDecimal` |
| `Shared/Utilities/AppFormatting.swift`, `ErrorCancellation.swift` | 价格/百分比/紧凑数量格式化、错误归类 | `:core:model` + `:core:designsystem` | `BigDecimal` + `RoundingMode.HALF_UP` + `tnum` |
| `Shared/LiveActivities/VicuDeepLink.swift` | Deep Link 路由解析 | `:core:model` / `:app` (`navigation`) | 解析 `vicu://` OAuth 与资产详情深链 |
| `Services/Signing/**` (`DeviceKeyStore.swift`, `RequestSigner.swift`, `RequestSigningInterceptor.swift`) | P-256 X9.63 公钥、RFC 7638 JWK Thumbprint、`VICU-SIG-V1` 签名、时钟纠偏 | `:core:storage` (`AndroidKeystoreDeviceKeyStore`) + `:core:network` (`VicuRequestSigner`) | **P0 红线对齐**：与 `RequestSigningTests.swift` 共享黄金测试向量 |
| `Services/API/**`, `Services/VicuServer/**`, `Services/Alpaca/**`, `Services/Broker/**`, `Services/Realtime/**` | ConnectRPC、Alpaca REST/Stream、`BrokerGateway` 双通道适配器 | `:core:network` (`com.zhmushan.vicu.core.network.*`) | Ktor Client (OkHttp 引擎) + kotlinx.serialization |
| `Services/Auth/AlpacaOAuthCoordinator.swift` | `ASWebAuthenticationSession` OAuth 授权 | `:core:network` + `:app` (`CustomTabsIntent` + `vicu://` callback) | Chrome Custom Tabs + PKCE state 校验 |
| `Services/Credentials/**`, `Services/Configuration/**`, `Services/Persistence/SQLiteDatabase.swift` | Keychain 凭证/会话、SQLite WAL 缓存 | `:core:storage` (`com.zhmushan.vicu.core.storage.*`) | Android Keystore AES-GCM + Room WAL |
| `Services/PageServices/**`, `Services/Intelligence/**`, `Services/Risk/**`, `Services/App/**` | 页面数据聚合、AI 诊断、风险校验 | `:core:network` / `:app` (`data` & `domain`) | Kotlin Coroutines `Flow` + Repository |
| `DesignSystem/AppTheme.swift`, `AppTypography.swift`, `AppIcon.swift`, `Components/*.swift` | 色彩、字体、品牌图标、通用弹窗与表单组件 | `:core:designsystem` (`com.zhmushan.vicu.core.designsystem.*`) | Compose Material 3 + 自定义 Token + Haze 玻璃条 |
| `DesignSystem/Charts/**` (`Engine`, `Interaction`, `Models`, `Options`, `Rendering`, `Views`) | K 线坐标引擎、降采样、期权收益图、手势仲裁 | `:core:charts` (`com.zhmushan.vicu.core.charts.*`) | Compose `Canvas` + `pointerInput` 方向仲裁 |
| `App/AppModel/**`, `App/VicuApp.swift`, `App/Info.plist` | 应用状态中枢、路由与 URL Scheme | `:app` (`VicuApplication`, `MainActivity`, `AndroidManifest.xml`) | Navigation Compose + SavedState/StateFlow |
| `Features/{Home,Markets,Orders,Positions,AssetDetail,OptionDetail,Trade,Watchlists,Search,Alpaca,Settings,More,Risk,Notifications}/**` | 全业务界面与页面状态机 (`*Store.swift`) | `:app` (`com.zhmushan.vicu.feature.*`) | Compose Screen + `ViewModel` |
| `Resources/Localizable.xcstrings`, `Localization/L10n.swift` | 1,243 条中英双语文案与复数规则 | `android/app/src/main/res/values{,-zh-rCN}/strings.xml` | `export_strings.py` 自动转换与校验 |
| `Resources/AppIcon.icon/**`, `Resources/Assets.xcassets/**`, `assets/{brand,icons}/**` | 分层 V 标、Tab 图标资源 | `:core:designsystem` / `:app` (`res/drawable`) | 转换为 VectorDrawable / Adaptive Icon |
| `Widgets/**`, `Features/LiveActivities/**`, `Services/LiveActivities/**`, `Shared/LiveActivities/*Card.swift`, `InteractivePopGestureRestorer.swift` | WidgetKit、ActivityKit 灵动岛、UIKit 手势修补 | **不直接映射**（标记 `IGNORE_IOS_ONLY`） | Android 预测性返回原生支持；桌面组件/实时通知留待 Phase 3B |
| `vicuTests/**` | 业务与协议单测 | 各模块 `src/test/java/...` | JUnit4 + Coroutines Test 对等覆盖 |

---

## 3. 技术栈选型与版本锁定

### 3.1 构建与 UI 核心（Phase 0 已落地锁定）
| 类别 | 选型 | 锁定版本 | 选型依据 |
|---|---|---|---|
| 构建工具 | Gradle Wrapper / AGP / Kotlin | Gradle `9.8.2` · AGP `9.5.0` · Kotlin `2.4.21` | AGP 9.5 原生内置 Kotlin 支持（无需 `kotlin-android` 插件），编译目标 `JVM 17`，支持 Android 17 (`compileSdk = 37`, `minSdk = 26`, `targetSdk = 37`) |
| UI 框架 | Jetpack Compose BOM | `2026.09.00` (Material 3, Foundation, UI) | 与 SwiftUI 声明式范式一致，原生支持动态字体与 `tnum` |
| 玻璃渲染 | `dev.chrisbanes.haze` (`haze`, `haze-glass`) | `2.0.1` | 唯一成熟的 Compose 实时背景模糊与 Liquid Glass 样式库（见 §3.3 降级策略） |
| 活动容器 | `androidx.activity:activity-compose` · `core-ktx` | `1.13.0` · `1.19.1` | Edge-to-Edge 与系统栏对比度控制 |
| 单元测试 | JUnit 4 | `4.13.2` | 稳定快速运行纯 JVM 单测（金融精度、协议常量、导出资源检查） |

### 3.2 Phase 1~3 扩展依赖规划（已核验最新稳定版本）
| 领域 | 选型 | 目标版本 | 用途 |
|---|---|---|---|
| 图标库 | `com.composables:icons-lucide` | `1.1.0` | 通用线性系统图标，搭配 Vicu 定制 Tab/V 标 VectorDrawable |
| 网络与长连接 | Ktor Client (`ktor-client-okhttp`) + OkHttp + `kotlinx-serialization-json` | Ktor `3.6.2` · OkHttp `5.5.1` · Serialization `1.13.0` | HTTP/2 连接池复用、WebSocket 行情与交易活动流、严格 JSON 解码 |
| 异步调度 | `kotlinx-coroutines-android` | `1.11.0` | `StateFlow` 单向数据流与并发协程池 |
| 本地存储 | Room (SQLite WAL) + Android Keystore | Room `2.8.5` | 离线冷启动秒开缓存 + 硬件级密钥与 AES-GCM 会话存储 |
| 导航与 OAuth | `navigation-compose` + `androidx.browser:browser` | Navigation `2.10.2` | 类型安全路由栈 + Chrome Custom Tabs 拉起 OAuth 2.0 PKCE |

### 3.3 `dev.chrisbanes.haze` 渲染与掉帧降级策略
1. **硬件条件门禁**：仅在 `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` (API 31+, 支持硬件 `RenderEffect`) 且 `glassEnabled == true` 时启用 `Modifier.hazeGlass(input = HazeInput.Sources(hazeState), style = GlassStyle.regular, performanceMode = HazePerformanceMode.Balanced)`。
2. **老设备与低内存降级**：API 26~30 或 `ActivityManager.isLowRamDevice == true` 时，自动关闭实时背景采样，退回半透明高可读纯色胶囊（`groupedSurface.copy(alpha = 0.92f)` + `1.dp` `divider` 描边）。
3. **省电与动态掉帧降级**：接入 `PowerManager.isPowerSaveMode` 与 `JankStats` 监测；若连续滑动窗口掉帧超过阈值，自动从 `Balanced` 切换至 `Performance` 或关闭模糊层，确保 120Hz 列表滚动不掉帧。
4. **作用域硬约束**：`Modifier.hazeSource(hazeState)` 仅挂在主滚动内容容器外层，玻璃容器仅限底部悬浮栏 / 悬浮交易条，严禁给列表卡片或子按钮叠加玻璃。

---

## 4. Phase 0 ~ Phase 3B 里程碑验收 Gate 与风险矩阵

### 4.1 分阶段里程碑与 Gate
| 阶段 | 核心交付 | 客观验收 Gate |
|---|---|---|
| **Phase 0（当前）** | 公开 Fork 建仓、`testflight.yml` 隔离、跟上游基建（`MODULE_MAP.yaml` / `SYNC_STATE.json` / `sync_upstream.py` / `export_strings.py`）、6 模块 Gradle 骨架、`VicuTheme` + `BigDecimal` 核心、独立 Android CI | 1. 零侵入 `git diff upstream/main -- ':!android' ':!.github/workflows/android*.yml'` 为空<br>2. 1,243 条双语文案导出并自检通过<br>3. `./gradlew :app:assembleDebug testDebugUnitTest` 退出码 0<br>4. 真机冷启动并截图验证 `VicuTheme` |
| **Phase 1（鉴权与只读链路）** | Android Keystore P-256 `VICU-SIG-V1` 签名器、Clock Skew 自动修正、`vicu://` Custom Tabs OAuth + Alpaca Key 加密管理、`BrokerGateway`、Room WAL 缓存、Home 与 Positions 首屏只读 | 1. 签名器通过上游 `RequestSigningTests.swift` 全部黄金向量<br>2. 实机完成 OAuth / API Key 登录与账户持仓拉取<br>3. 断网冷启动首帧直出本地缓存（零全屏菊花） |
| **Phase 2（行情、图表与交易核心）** | `:core:charts` Compose Canvas K 线/收益图与方向仲裁手势、0ms 延迟定制交易键盘、`OrderDraft` 现金优先校验与 `BigDecimal` FIFO 盈亏卡、AssetDetail / Markets / Watchlists / Search、WebSocket 实时行情 | 1. 图表纵向滑动不与 `LazyColumn` 冲突且左侧 24dp 预测返回正常<br>2. FIFO 计算结果与 iOS 测试集 100% 精确一致<br>3. 模拟盘下单/改价/撤单闭环通过 |
| **Phase 3A（期权、AI 与完整体验）** | OptionChain & OptionTradeView（`100×` 乘数）、Orders 高级筛选、AI Copilot 抽屉、Themes & Market Pulse、Offscreen `GraphicsLayer` 分享海报 PNG 导出、推送通知 | 1. 所有 1:1 P1 页面走查通过 `android/AGENTS.md` 清单<br>2. 期权下单与分享海报导出实机验证通过 |
| **Phase 3B（性能优化与分发）** | Baseline Profile 生成、`JankStats` 120fps 压测、Android Glance 桌面组件 / 进行中通知（替代 iOS Live Activities）、Release R8 混淆与签名流水线 | 1. Release 包体积与冷启动 P95 达标<br>2. 线上崩溃率与 OOM 回归基线清零 |

### 4.2 关键技术风险与应对预案
| 风险点 | 影响 | 缓解方案 |
|---|---|---|
| **OEM Keystore / StrongBox 碎片化** | 部分国产 ROM（HyperOS / ColorOS）StrongBox 密钥生成或 P-256 签名格式差异 | 优先尝试 TEE 硬件 Keystore（StrongBox 仅作可选增强且失败自动回落 TEE），统一将 DER (`ASN.1`) ECDSA 签名规范化为 64-byte raw `r || s` 以严格匹配 `VICU-SIG-V1` |
| **`VICU-SIG-V1` 规范化串字节偏差** | 请求被 `vicu-server` 拒绝（401/403）或时钟漂移报错 | 在 OkHttp `Interceptor` 层直接取最终发送的 `target` 与原始 `body` 字节计算 SHA-256 Base64URL；遇 `CLOCK_SKEW` 响应自动更新内存偏移并重签重试 |
| **Haze 在高刷屏上的 GPU 过绘** | 复杂列表滚动掉帧 | 严控单页最多 1 个悬浮玻璃层；配合 §3.3 降级开关；在真机用 GPU Profile / `dumpsys gfxinfo` 实测帧耗时 |
| **上游 `starriv/vicu` 快速迭代漂移** | 协议字段、错误码或文案新增未及时同步 | 每次拉取上游运行 `sync_upstream.py` 自动分类，CI 强制校验 `export_strings.py --check` |
