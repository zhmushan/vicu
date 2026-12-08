# Vicu Android Engineering Guidelines (`android/AGENTS.md`)

> **结论前置**：Vicu Android 客户端采用「顶层 `android/` 绝对零侵入隔离 + 6 模块务实架构 + 与 iOS (`starriv/vicu`) 对齐的设计/金融纪律」。任何新增功能、组件重构与同步上游变更，均须严格遵守本规范并通过本地构建、单测与真机验证门禁。

---

## 1. 目录零侵入红线与分支纪律

| 维度 | 强制规范（Must） | 禁止行为（Must Not） |
|---|---|---|
| **工作目录边界** | 全部 Android 源码、Gradle 配置、文档、脚本严格放在顶层 `android/`；唯一允许位于 `android/` 外的改动为 `.github/workflows/android-ci.yml` | 修改根目录任何 Swift、Xcode、`.gitignore`、`AGENTS.md`、`.claude/`、`testflight.yml` 或 iOS `Resources/` 文件 |
| **分支纪律** | `main` 始终与 `upstream/main` (`starriv/vicu`) fast-forward 对齐；全部 Android 开发提交落在 `android` 分支及特性子分支 | 向 `main` 分支提交任何 Android 改动或破坏快进历史 |
| **零侵入校验门禁** | 每次 commit / push 前执行 `git diff upstream/main -- ':!android' ':!.github/workflows/android*.yml'`，输出必须为空 | 跳过零侵入校验直接推送 |
| **包名与 OAuth 协议** | `applicationId = "com.zhmushan.vicu"`；`AndroidManifest.xml` 保留 `vicu://` OAuth 回调 scheme（`ACTION_VIEW` + `BROWSABLE`） | 擅自更改回调 scheme 导致与 `vicu-server` / Alpaca OAuth 不兼容 |

---

## 2. 设计系统对齐规范（对标根目录 `AGENTS.md` 与 `.claude/rules/ios-design-guidelines.md`）

### 2.1 材质、表面层级与圆角
- **页面底色与卡片层次**：
  - Light：`pageBackground = #F2F2F7`、`groupedSurface = #FFFFFF`
  - Dark：`pageBackground = #000000`、`groupedSurface = #1C1C1E`
  - 卡片统一使用 **18dp 无描边圆角表面**（`VicuTheme.spacing.cardRadius = 18.dp`），靠背景与卡片明度差分层；**静默态严禁外圈描边**，仅当前获得焦点的输入卡片显示 `1.5.dp` 语义色焦点环。
- **Liquid Glass（`dev.chrisbanes.haze`）分层红线**：
  - **仅允许用于悬浮控制层**：底部悬浮导航栏（`VicuGlassPillBar`）、悬浮底部交易操作条、键盘上方辅助工具条。
  - **严禁用于滚动内容区**：列表行、资产卡片、`SymbolLogoView`、头像圈、筛选胶囊一律禁止玻璃效果；**严禁玻璃叠玻璃（Glass-on-Glass）**。
  - **强制降级兜底**：API < 31（无原生 `RenderEffect`）或检测到低内存 / 掉帧时，必须自动降级为高可读性半透明纯色表面（`groupedSurface.copy(alpha = 0.92f)` + 极细分隔线）。

### 2.2 品牌图标、WCAG 色彩与排版
- **品牌标志**：延续 iOS 26 分层几何 V 标（后层珊瑚红跌势 `#FF453A → #E11D48` + 前层翡翠绿涨势 `#34D399 → #059669`，底部同心交叠），由 `:core:designsystem` `VicuBrandMark` 提供纯矢量绘制。
- **色彩克制**：
  - 品牌强调色 `brand = #10B981`（搭配 `#FFFFFF` 前景）；WCAG 文本色 `brandText` 在浅色模式解析为 `#059669`，深色模式解析为 `#34D399`。
  - 筛选胶囊、快捷仓位高亮优先使用黑白反色（`actionPrimary` / `actionPrimaryForeground`），`positive`/`negative` 严格限定于交易方向、涨跌幅、盈亏与首页组合曲线；`warning` 严格限定于杠杆/融券、进行中状态与权限警告。
- **等宽数字与字号**：所有价格、股数、金额、百分比、时间戳、账号编号必须开启 `fontFeatureSettings = "tnum"`（`VicuTheme.typography.withTabularNumbers()`），防止行情刷新横向抖动。

### 2.3 交互、动效、手势与无障碍
- **零延迟打字原则**：用户主动点击数字键盘或输入价格/股数时 **0ms 瞬时直出**，严禁挂数值滚动动画；仅被动行情报价允许克制过渡（`~150ms`）。
- **手势仲裁**：纵向滚动容器内的交互式 K 线图 / 期权收益图仅消费横向拖拽（`|vx| > |vy|`）或短按十字线，纵向滚动交还父容器，左侧 `24.dp` 边缘完整留给 Android 预测性返回（Predictive Back）。
- **无障碍与安全闭环**：可点击热区 `≥ 48×48dp`；所有不可逆操作（撤单、平仓、删自选、清除密钥）必须弹出显式确认；加载失败态提供「重试」入口，禁止警告/错误提示使用绿色成功态。

---

## 3. 金融精度与专业术语硬约束

| 约束项 | 强制要求 |
|---|---|
| **精确十进制计算** | 所有金额、价格、股数、合约数、购买力、Tick 步长、FIFO 已实现/未实现盈亏（含期权 `100×` 乘数）**强制使用 `java.math.BigDecimal`**，严禁在任何金融域逻辑中使用 `Double` 或 `Float`（Canvas 绘制像素坐标除外） |
| **本地化小数输入** | 小数解析统一走 `:core:model` `DecimalParser`，同时兼容 `.` 与 `,` 小数点分隔符 |
| **现金优先默认值** | 股票买入默认仅使用现金购买力，卖出默认仅可卖可用持仓；盘前盘后默认关闭（显式开启时以 `DAY` ±3% 保护限价提交并明确提示） |
| **双语券商术语表** | 中英文术语严格对齐 `.claude/rules/ios-design-guidelines.md` §7.3（如 `已实现盈亏 / Realized P&L`、`未实现盈亏 / Unrealized P&L`、`最新价 / Last Price`、`委托数量 / Order Qty` 等），文案由 `export_strings.py` 自动从上游同步 |

---

## 4. 跟上游同步流程与构建门禁

### 4.1 上游同步标准操作（SOP）
1. 运行干跑分析脚本查看 `SYNC_STATE.json` 记录锚点至 `upstream/main` 的分类变更：
   ```bash
   python3 android/upstream/scripts/sync_upstream.py --dry-run
   ```
2. 根据 `android/upstream/MODULE_MAP.yaml` 四档分级处理：
   - `P2_AUTO_L10N`：`Resources/Localizable.xcstrings` 变动由 `export_strings.py` 全自动生成并校验 Android `strings.xml`。
   - `P0_PROTOCOL_CORE`：`Services/Signing`、`Services/VicuServer`、`Services/Alpaca`、`Models/OrderDraft` 等协议/风控改动须人工 1:1 审计并补充 JVM 单测。
   - `P1_FEATURE_UI`：UI / 交互 / 图表更新按 Android Compose 规范适配到 `:core:designsystem`、`:core:charts` 或 `:app`。
   - `IGNORE_IOS_ONLY`：SwiftUI / Xcode / ActivityKit / WidgetKit / TestFlight 仅记录跳过。
3. 确认资源导出一致：
   ```bash
   python3 android/upstream/scripts/export_strings.py --check
   ```

### 4.2 提交前必过门禁
```bash
# 1. 零侵入检查（输出必须为空）
git diff upstream/main -- ':!android' ':!.github/workflows/android*.yml'

# 2. 文案导出一致性校验
python3 android/upstream/scripts/export_strings.py --check

# 3. 编译与全模块单测
cd android && ./gradlew :app:assembleDebug testDebugUnitTest --console=plain

# 4. 真机安装点亮（若连接真机）
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -S -W -n com.zhmushan.vicu/.MainActivity
```
