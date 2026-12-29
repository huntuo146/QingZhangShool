# 轻账校园（CampusLedger）多语言本地化与多货币支持设计文档

- **日期**：2026-12-29
- **基线版本**：`v1.3`（`HEAD 8bb08b2`，`versionCode = 19`）
- **目标版本**：`v1.4`
- **范围定位**：一期覆盖 **Android App 全量界面 + 协议/隐私政策 + 桌面小组件/通知多语言**、**24 国/地区货币体系（规则 A：默认货币沿用 + 单笔手记可选独立币种 + 洞察防错加）**，以及后端 **AI 消费顾问报告、分账群发结算文案与洞察文案** 随所选语言/货币输出。

---

## 1. 项目意图与背景（Intent & Why）

当前轻账校园（`v1.3`）仅支持简体中文与单一人民币（`CNY` / `¥`），所有界面文案基本硬编码在 74 个 Kotlin 文件中，数据库与前后端金额链路隐式绑定两位小数人民币。

本次迭代旨在让不同语言区域及海外/港澳台高校用户都能原生、自然地使用轻账校园：
1. **开箱即本地化**：首次启动 App 时在用户协议之前弹出语言/地区选择窗口，用户选中语言/地区后，立即用该语言展示协议与全部界面，并自动匹配当地默认货币。
2. **多币种灵活记账、零汇率风险**：用户可在设置页自由更改默认货币（支持全球 20+ 常见国家/地区货币，即使暂未支持对应语言也可选用），原有未指定币种的历史/导入账单全部自动沿用新默认货币；同时支持在「手动记一笔」时为单笔账单指定独立币种，在不引入外部汇率接口的前提下通过洞察分币种汇总杜绝跨币种错加。
3. **高还原本地化体验与稳固排版**：严格沿用轻账校园 2.0 设计规范（`LedgerTheme` + `AdaptiveLayout`），确保繁体中文区分港澳与台湾惯用词、英/日/西/德符合原生消费类 App 表达习惯，并防止德语/西班牙语长文本引发按钮截断、导航栏挤压或卡片溢出。

---

## 2. 目标、非目标与反目标

### 目标（Goals）
1. **8 个启动语言/地区入口（6 套核心语言，港澳台繁中独立地区化）**：
   - `zh-CN`：简体中文（中国大陆） → 默认 `CNY`（`¥`）
   - `zh-HK`：繁體中文（中國香港） → 默认 `HKD`（`HK$`）
   - `zh-MO`：繁體中文（中國澳門） → 默认 `MOP`（`MOP$`）
   - `zh-TW`：繁體中文（中國台灣） → 默认 `TWD`（`NT$`）
   - `en`：English → 默认 `USD`（`$`）
   - `ja`：日本語 → 默认 `JPY`（`¥` / `JP¥`）
   - `es`：Español → 默认 `EUR`（`€`）
   - `de`：Deutsch → 默认 `EUR`（`€`）
2. **全端界面与协议本地化**：覆盖首次启动弹窗、《用户服务协议》与《隐私保护政策》、权限引导、认证页、4 大主 Tab（洞察/账单/分账/设置）、AI 消费顾问、周期账单、心愿单、更新弹窗、通知与桌面小组件；预设分类展示名随语言映射。
3. **24 种国家/地区货币 + 规则 A**：
   - 设置页提供可搜索的全球主流货币列表（涵盖暂无语言支持的国家/地区货币），更改默认货币后所有未锁定币种（`currency = NULL`）的账单、预算、分账、图表与小组件即时沿用。
   - 手动记账/编辑账单支持选择「跟随默认货币」或指定单笔独立货币；月度/周期洞察仅汇总「默认币种 + `NULL`」，异币种单列小计展示，绝不跨币种相加。
4. **一期后端协同**：
   - `transactions` 表无损增量迁移增加可空 `currency` 字段，向下 100% 兼容 `v1.3` 客户端。
   - 客户端请求自动透传 `Accept-Language` 与 `X-Default-Currency`，后端 AI 消费顾问（在线 Prompt 与离线规则简报）、分账群发结算文案（`share_text`）及洞察异常/预测文案同步遵循所选语言与货币。

### 非目标（Non-Goals，一期不做）
- **不做实时/历史汇率换算**：不接入第三方汇率 API，不自动把 `USD` 折算成 `CNY` 混入总预算。
- **不做后端全量报错码重构、多语言验证码邮件、多语言一键演示数据生成及多语言自然语言快速记账解析**：以上留作二期独立迭代（一期客户端 `ApiErrorParser` 保持兼容，不强改 8 个 API 模块的所有中文 `HTTPException.detail`）。
- **说明**：认证页内嵌的 `backend/app/static/captcha.html` 属于登录/注册首屏体验，一期纳入轻量本地化（仅前端透传 `?lang=` 参数 + 静态页状态提示字典 + 映射阿里云验证码 2.0 官方支持语言 `cn` / `tw` / `en`）。
- **不做微信/支付宝导出文件以外的海外银行/PayPal CSV 解析器**：微信/支付宝导入仍默认写入 `currency = NULL`（沿用当前默认货币）。
- **不做分账组内混合多币种拆单**：单次分账组内结算统一沿用当前默认货币。
- **不新增 `AppCompat` 依赖**：继续使用轻量 `ComponentActivity`，保持 APK 体积精简与零重构风险。

### 反目标（Anti-Goals，哪怕技术跑通也算失败的情况）
- **切币种导致 100 倍数值畸变**：从 `CNY`（2 位小数）切到 `JPY`/`KRW`/`VND`（0 位小数）时，原有 `50.00` 变成 `5,000` 或 `5000` 变成 `50.00`（必须靠统一 `×100` 定标杜绝）。
- **跨币种直接相加出假账**：把默认币种 `¥50` 和手动选的 `$10` 直接求和显示为 `¥60` 或计入预算超支预警。
- **机翻腔与德/西长词撑爆排版**：底栏 Tab 换行重叠、金额被长标题挤出屏幕、港澳台繁中混用大陆术语（如香港界面出现“外卖/隐私政策/设置”而非“外賣/私隱政策/設定”）。
- **老版本升级打断或数据损坏**：已同意协议的 `v1.3` 老用户升级后被强弹语言引导或历史账单丢失/乱码；或引入 `Float`/`Double` 破坏“金额全整数定标”铁律。

---

## 3. 架构约束（Constraints）

- **整数定标铁律（Fixed-Scale Centi-Units）**：前后端数据库与接口的 `*_cents` 字段统一维持 **`主单位 × 100` 的整型定标**（例如 `¥50.00` 存 `5000`，`JP¥800` 存 `80000`），严禁 `Float`/`Double` 运算。
- **大面额防溢出**：高面额零小数币种（如 `VND` 越南盾、`IDR` 印尼盾、`KRW` 韩元）在 `×100` 下年度汇总可能超过 32 位 `Int.MAX_VALUE`（约 2,147 万主单位）；SQLite 与 Python 原生 64 位/无限精度安全，Android 侧相关金额 DTO、格式化器与输入解析需升级至 `Long`（兼容保留旧签名或平滑迁移调用点）。
- **2C2G 低内存与无损迁移**：后端不新增第三方 Python 依赖；SQLite 变更仅在 `backend/app/db/database.py` 增加幂等 `ALTER TABLE` 迁移函数，绝不删改表数据。
- **设计规范一致**：严格复用 `LedgerTheme.colors`、`LedgerTheme.typography`、`LedgerShapes`、`LedgerMotion` 与 `AdaptiveLayout`（`Compact <600dp` / `Medium 600–839dp` / `Expanded ≥840dp`），所有新建弹窗和选择器在手机、折叠屏与横竖屏平板上均有合理限宽与居中表现。
- **CI 校验**：本地无 JDK/Gradle，Kotlin 改动须特别严谨并最终通过 GitHub Actions `Android APK Build`（含单测 + R8 打包 + DEX 审计）；后端通过 `Backend CI` 全量 `pytest`。

---

## 4. 方案对比与选型（Approaches）

在架构决策阶段评估了三套路线：

| 方案 | 核心思路 | 取舍结论 |
| :--- | :--- | :--- |
| **方案 A（已选定）** | **Android 标准 `res/values-*` 资源 + `MainActivity` 轻量 `Context` 包装 / `CompositionLocal` + 规则 A 后端最小增量** | 符合 Android 官方生态，桌面小组件、通知、清单与 Compose 共用同一套 `strings.xml`，不引入 `AppCompat`，后端改动克制且 100% 向下兼容。 |
| 方案 B | 纯 Kotlin `AppStrings` 接口字典 + `CompositionLocal` | 无法和 XML 小组件/系统通知共用，维护两套词库，且 8 份语言全编入 DEX 体积膨胀、丧失 Android Lint 漏翻检查。 |
| 方案 C | 引入 `AppCompat` Per-App Language + 前后端全量错误码/多语邮件/多语演示数据改造 | 改动面翻倍、风险和周期过重，偏离一期优先交付 App 界面与协议本地化的节奏，适合拆入二期。 |

---

## 5. 详细架构与模块设计

### 5.1 语言与地区体系（`LocaleCatalog.kt`）

定义唯一语言元数据表 `AppLanguageOption`（纯 Kotlin，可纯 JVM 单测）：

| `tag`（持久化键值） | 原生展示名（选单始终以母语展示） | 地区说明副标 | Android 资源目录 | 默认绑定货币 |
| :--- | :--- | :--- | :--- | :--- |
| `zh-CN` | 简体中文 | 中国大陆 | `values`（默认） | `CNY` |
| `zh-HK` | 繁體中文 | 中國香港 | `values-zh-rHK` | `HKD` |
| `zh-MO` | 繁體中文 | 中國澳門 | `values-zh-rMO` | `MOP` |
| `zh-TW` | 繁體中文 | 中國台灣 | `values-zh-rTW` | `TWD` |
| `en` | English | International | `values-en` | `USD` |
| `ja` | 日本語 | 日本 | `values-ja` | `JPY` |
| `es` | Español | España / LatAm | `values-es` | `EUR` |
| `de` | Deutsch | DACH | `values-de` | `EUR` |

- **资源加载机制（不依赖 `AppCompat`）**：
  - `LocaleContextHelper.wrap(base: Context, languageTag: String): Context` 使用 `Configuration(base.resources.configuration)` + `setLocale(Locale.forLanguageTag(languageTag))` 调用 `createConfigurationContext(config)` 返回本地化 `Context`。
  - **Compose 即时切换**：`MainActivity` 既在 `attachBaseContext()` 注入已持久化语言（保证系统原生标题/权限回调/启动瞬间一致），又在 `setContent` 内监听 `preferencesVersion` 实时计算 `localizedContext = remember(languageTag) { LocaleContextHelper.wrap(this, languageTag) }` 并通过 `CompositionLocalProvider(LocalContext provides localizedContext, LocalAppCurrency provides activeCurrency, LocalAppLanguage provides languageTag)` 透传给整棵 Compose 树。
  - **重要工程细节**：Compose 的 `stringResource(R.string.*)` 底层读取 `LocalContext.current.resources`，但**所有非 Compose 场景（`ViewModel`、Repository、`AppUpdateManager`、`LedgerNotifier`、`CampusLedgerWidgetProvider`）必须从 `LocaleContextHelper.localizedContext(appContext, prefs.appLanguage)` 获取资源**，绝不能直接用未包装的 `applicationContext.getString(...)`，否则切语言后 Toast/Snackbar/通知/小组件会停留在旧语言。
  - **地区繁中差异化**：
    - `values-zh-rHK` / `values-zh-rMO`：遵循港澳书面中文规范（如「賬單」「記賬」「外賣」「設定」「私隱政策」「登入」「電郵」「驗證碼」「預算」「分賬」「洞察」「儲存」）；`values-zh-rMO` 复用香港繁中词库并在涉及地区示例/默认说明处适配澳门（如默认 `MOP$` 展示示例）。
    - `values-zh-rTW`：遵循台湾标准繁体用词（如「帳單」「記帳」「外送」「設定」「隱私權政策」「登入」「電子郵件」「驗證碼」「預算」「分帳」「洞察」「儲存」）。
    - `values-es` / `values-de`：优先采用地道、简短的移动消费类产品动词与名词（例如底栏德语用 `Übersicht / Belege / Teilen / Mehr` 或 `Einst.`，西班牙语用 `Resumen / Gastos / Dividir / Ajustes`），禁止直译超长复合词。

### 5.2 多货币目录与固定定标算法（`CurrencyCatalog.kt` + `MoneyFormat.kt` + `AmountFormatter.kt`）

#### 货币目录（首批内置 24 个国家/地区货币，可扩展）
分为 **常用（Common）** 与 **更多国家与地区（More）** 两组，每项定义 `CurrencySpec(code, symbol, decimals, isCommon, searchKeywords)`，展示名称放进 `strings.xml`（`currency_name_cny` 等）随语言自动翻译：

- **常用组（10 种）**：
  - `CNY`（`¥`，2 位小数；默认月预算 `1,500`、IQR 下限 `100`、快捷筛选 `≥50 / ≥100`，与 `v1.3` 完全一致）
  - `HKD`（`HK$`，2 位小数；默认月预算 `3,000`、IQR 下限 `200`、快捷筛选 `≥100 / ≥200`）
  - `MOP`（`MOP$`，2 位小数；默认月预算 `3,000`、IQR 下限 `200`、快捷筛选 `≥100 / ≥200`）
  - `TWD`（`NT$`，2 位小数；默认月预算 `10,000`、IQR 下限 `500`、快捷筛选 `≥300 / ≥500`）
  - `USD`（`$`，2 位小数；默认月预算 `500`、IQR 下限 `30`、快捷筛选 `≥15 / ≥30`）
  - `EUR`（`€`，2 位小数；默认月预算 `500`、IQR 下限 `30`、快捷筛选 `≥15 / ≥30`）
  - `JPY`（`JP¥`，**0 位小数**；默认月预算 `50,000`、IQR 下限 `3,000`、快捷筛选 `≥1,000 / ≥3,000`。为避免人民币与日元 `¥` 在混排时视觉混淆，统一 `CNY` 用 `¥`、`JPY` 用 `JP¥`）
  - `GBP`（`£`，2 位小数；默认月预算 `400`、IQR 下限 `25`、快捷筛选 `≥15 / ≥30`）
  - `KRW`（`₩`，**0 位小数**；默认月预算 `500,000`、IQR 下限 `30,000`、快捷筛选 `≥10,000 / ≥30,000`）
  - `SGD`（`S$`，2 位小数；默认月预算 `600`、IQR 下限 `35`、快捷筛选 `≥15 / ≥30`）
- **更多国家与地区（14 种）**：
  - `AUD`（`A$`，2）、`CAD`（`C$`，2）、`CHF`（`CHF `，2）、`NZD`（`NZ$`，2）、`MYR`（`RM`，2）、`THB`（`฿`，2）、`VND`（`₫`，**0**，默认月预算 `5,000,000`）、`IDR`（`Rp`，**0**，默认月预算 `3,000,000`）、`PHP`（`₱`，2）、`INR`（`₹`，2）、`RUB`（`₽`，2）、`MXN`（`MX$`，2）、`BRL`（`R$`，2）、`SEK`（`kr `，2）
  - 每种货币均在 `CurrencyCatalog.kt` 与 `backend/app/core/i18n.py` 配齐 `default_budget_cents`、`anomaly_floor_cents` 与两档快捷金额筛选阈值，避免非人民币（尤其是高面额零小数货币）未设预算时按 `1,500` 误报超支。

#### 固定定标（`× 100`）与格式化规则
1. **统一存储定标**：无论币种 `decimals` 是 `0` 还是 `2`，数据库和 API 的 `*_cents` 一律表示 `主单位 × 100`（64 位 `Long` / SQLite `INTEGER`）。
   - `decimals == 2`（如 `USD`）：输入 `"12.50"` → `1250L`；展示 `1250L` → `"$12.50"`；输入支持至多 2 位小数。
   - `decimals == 0`（如 `JPY` / `KRW` / `VND` / `IDR`）：输入 `"800"` → `80000L`（拒绝小数点输入，如 `"800.5"` 返回非法）；展示 `80000L` → `"JP¥800"`；若已有来自 2 位小数币种的历史 `currency = NULL` 账单（如 `1250L`）被用户切成 `JPY` 展示，采用 `HALF_UP` 四舍五入到整主单位（`13` → `JP¥13`），且数据库原值 `1250L` 不被破坏，切回 `CNY` 依然是 `¥12.50`！
2. **输入解析升级（`MoneyFormat.kt`）**：
   - 新增 `parseAmountToCents(raw: String, currency: CurrencySpec): Long?`：剥离通用货币符号前缀（含 `¥￥$€£₩฿₫₱₹₽` 及 `HK$`/`MOP$`/`NT$`/`JP¥`/`A$`/`C$`/`S$`/`RM`/`Rp`/`CHF`/`kr`）与千分位逗号；当 `currency.decimals == 0` 时仅允许 `^\d+$` 并 `BigDecimal(text).movePointRight(2).longValueExact()`；当 `currency.decimals == 2` 时允许 `^\d+(?:\.\d{1,2})?$`；上限护栏设定为 `<= 999_999_999_999L`（约 100 亿主单位，足够覆盖越南盾/印尼盾大额消费且远离 `Long.MAX_VALUE` 溢出风险）。
   - 保留原 `parseYuanToCents` 与 `formatCents` 方法签名（内部委托至默认 `CNY`）避免破坏旧单测，同时新增支持 `Long` 与 `CurrencySpec` 的重载。
3. **格式化与隐私遮罩（`AmountFormatter.kt` + `AmountText.kt`）**：
   - `AmountFormatter` 全部方法增加 `currency: CurrencySpec = CurrencyCatalog.CNY` 参数并支持 `Long`：
     - `formatAbsolute(cents: Long, currency, withSymbol, omitZeroDecimals)`：`decimals == 0` 时永远不输出小数部分。
     - `splitHeroParts(cents: Long, currency)`：`decimals == 0` 时 `decimalPart = ""`，`HeroAmountText` 自动隐藏小数段且不留多余空隙；自动降字号阶梯由 `40 → 36 → 32` 扩展到 `40 → 36 → 32 → 28`（兼顾长符号如 `MOP$` 或百万级 `VND` 不换行不省略）。
     - `maskAmountsInText(text: String, privacyMode: Boolean)`：正则扩展覆盖所有已注册货币符号（`JP¥|HK\$|MOP\$|NT\$|MX\$|NZ\$|R\$|A\$|C\$|S\$|CHF\s|RM|Rp|[¥￥$€£₩฿₫₱₹₽]`），确保 AI 报告正文在任意货币下开启隐私模式均完整遮罩。
   - `AmountText.kt` 的 `HeroAmountText` / `FormattedAmountText` / `TransactionAmountText` 新增可选参数 `currency: CurrencySpec = LedgerTheme.currency`，调用方不传时自动跟随全局默认货币，账单单行组件只需传入 `CurrencyCatalog.resolve(bill.currency, defaultCurrency)` 即可！

### 5.3 首次启动流程与设置页交互

#### 首次启动顺序（[AppNavHost.kt](file:///d:/ai/QingZhangShool/android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt)）
1. **老用户无缝升级兼容（设计决策）**：
   - 在 `SecurePrefs` 新增 `appLanguage: String`（空串代表未选）、`defaultCurrencyCode: String`（默认 `"CNY"`）、`currencyManuallyOverridden: Boolean`（默认 `false`）、`languageOnboardingCompleted: Boolean`（默认 `false`）。
   - **升级判定**：如果 `userAgreementAccepted == true` 且 `languageOnboardingCompleted == false`（即从 `v1.3` 升级上来的老用户），自动静默视作已完成引导并保持 `zh-CN` + `CNY`，**绝不阻断老用户正常打开 App**；仅新装用户（`!languageOnboardingCompleted && !userAgreementAccepted`）先弹出语言选择窗口。
2. **Step 1：首次启动语言/地区选择弹窗（`LanguageOnboardingDialog`）**：
   - 视觉沿用 `UserAgreementGateDialog` 的 2.0 卡片风（画布底 + 圆角白卡 + 顶部双卡 Logo 徽标 + 砚青蓝主按钮），大屏/平板限宽居中（`maxWidth = 480.dp`）。
   - 自动根据设备系统 `Locale.getDefault()` 预高亮最匹配的语言/地区项（匹配不到则默认高亮 `zh-CN`）。
   - 列表中每项单行展示「原生语言名 + 地区副标」与右侧轻量「默认币种胶囊（如 `HKD · HK$`）」，点击选中立即实时预览当前弹窗的标题与按钮文案；底部主按钮确认后同步写入 `appLanguage`、`defaultCurrencyCode = option.defaultCurrencyCode`、`languageOnboardingCompleted = true`，进入 Step 2。
3. **Step 2：《用户服务协议与隐私政策》弹窗（`UserAgreementGateDialog`）**：
   - 立即以 Step 1 选定语言展示完整的服务协议与隐私政策条款；弹窗右上角放一枚克制的「地球图标 + 语言短码」按钮，允许用户误点语言时一步退回重选。
4. **Step 3：权限引导 → 登录/主页**：全程按选定语言渲染。

#### 设置页与手动记账交互
- **设置页（`SettingsScreen.kt`「显示与偏好」分组）**：
  - **语言 / Language**：弹出 `LanguagePickerSheet`（8 项）。切换语言后实时更新全 App 界面与桌面小组件；
    - **货币联动规则（设计决策）**：若 `currencyManuallyOverridden == false`（用户未手动覆盖过货币），切换语言时自动将默认货币切换为新语言对应的当地货币，并在底部 Snackbar 提示“已切换语言并同步默认货币为 XXX”附「保留原货币」撤销按钮；若用户此前手动改过货币（`currencyManuallyOverridden == true`），切换语言时**保留用户的自定义货币不动**，仅提示“已切换语言（默认货币保持 XXX）”。
  - **默认货币 / Default Currency**：弹出可搜索的 `CurrencyPickerSheet`（搜索框支持按 `USD` / `$` / 本地化名称 / 英文名过滤，下方分「常用」与「更多国家与地区」两组，已选项带砚青蓝勾选态）。选择后写入 `defaultCurrencyCode` 与 `currencyManuallyOverridden = true`，递增 `preferencesVersion`，触发洞察/账单/分账刷新及桌面小组件立即更新。
- **手动记账 / 编辑账单（`AddEditBillSheet.kt`）**：
  - 金额输入框左侧的静态 `¥` 升级为可点击的**货币胶囊**（如 `CNY ¥ ▾`，未自定义时显示当前默认货币，并带轻微 `fieldFill` 底色与下拉箭头）。
  - 点击打开同一个 `CurrencyPickerSheet`，顶部多出一项 **「跟随默认货币（当前：XXX）」**。
  - 若选中跟随默认货币，保存请求发送 `currency = null`（编辑旧单时若从独立币种切回跟随默认，发送 `currency = null` 且 `clear_currency = true`）；若选中独立币种（如 `USD`），发送 `currency = "USD"`，输入框占位符和小数键盘校验即时切换（如选 `JPY` 时提示整数输入）。
  - **账单列表与按日汇总（`BillsScreen.kt`）**：每笔账单用 `bill.currency ?: defaultCurrency` 格式化；若某一天包含多种不同币种，日汇总右侧按主币种显示总额，并在次行/后缀紧凑标出异币种笔数或小计，严禁不同币种直接相加。
  - **洞察页异币种轻提示（`DashboardScreen.kt` / `PeriodSummaryContent.kt`）**：当后端返回的 `other_currency_totals` 非空时，在概览卡底部渲染一条极克制的次级提示条（`fieldFill` 圆角胶囊 + 信息图标），例如「另含 `USD $10.00`、`JP¥800`（不计入主币种预算）」，点击可跳转账单页查看；为空时不占任何空间。

### 5.4 预设分类本地化映射（`CategoryLocalization.kt`）

为保证 100% 兼容历史 SQLite 数据、ML 分类器（`categorizer.py`）和商户规则库，**后端与数据库继续以既有中文预设分类名作为 canonical key 存储**（如 `"食堂正餐"`、`"外卖聚餐"`、`"奶茶零食"`、`"学习资料"`、`"日用百货"`、`"交通出行"`、`"休闲娱乐"`、`"其他支出"`、`"生活费"`、`"奖学金"`、`"兼职收入"`、`"其他收入"`，以及旧代码兼容别名 `"餐饮"`、`"外卖"`、`"交通"`、`"购物"`、`"学习"`、`"娱乐"`、`"日用"`、`"兼职"`、`"补贴"`、`"红包"`）。

Android 侧新增 `CategoryLocalization.displayName(context: Context, rawCategory: String): String`：
- 命中预设分类 key → 返回对应语言的 `R.string.cat_*` 本地化名称；
- 未命中（即用户自定义分类）→ 原样返回 `rawCategory`；
- 图标与配色（`ChartPalette.kt`）依然基于 `rawCategory`（canonical key）匹配，彻底不受翻译文本变化影响；所有向后端提交的请求字段（新增/编辑账单、分类筛选、子预算、周期规则、默认分类）均传 `rawCategory`。

### 5.5 排版防溢出与本地化质量守则

针对西班牙语与德语平均长度比中文长 30%–50% 的特性，实施时全项目强制执行以下布局铁律：
1. **底部 4 Tab 导航与平板侧栏**：标签严格控制在简短单词（`maxLines = 1`、`softWrap = false`、`overflow = TextOverflow.Ellipsis`），图标与文字间距保持规范不变。
2. **同行双元素保护**：所有「左标题 + 右金额 / 右开关 / 右按钮」的 `Row` 中，左侧文案区强制 `Modifier.weight(1f)`，右侧金额/控件保持 `wrapContentWidth` 且 `softWrap = false`，绝不让长德语文案把金额或按钮挤出屏幕。
3. **按钮与筛选胶囊**：分段控件（Segmented Control）与操作按钮文字采用原生简短动词，单行按钮设置 `maxLines = 1` + `TextOverflow.Ellipsis`；多选分类/标签组使用 `FlowRow` 或横向 `LazyRow`，不强塞固定宽度网格。
4. **Hero 大号金额自适应**：`HeroAmountText` 降级阶梯扩至 `40sp → 36sp → 32sp → 28sp`，长符号货币与千万级零小数金额不换行、不截断。
5. **合规文本完整本地化**：`LegalAndPermissionDialogs.kt` 内的《用户服务协议》与《隐私保护政策》全部章节拆分为 `strings.xml` 字符串资源，按 6 套语言（含港澳/台湾繁中差异）完整本地化，不留半句简体中文残留。

### 5.6 后端最小增量设计

1. **新增统一语言与货币工具 `backend/app/core/i18n.py`**（零第三方依赖）：
   - `resolve_locale(accept_language: str | None) -> str`：解析 `Accept-Language` 到 `{"zh-CN", "zh-HK", "zh-MO", "zh-TW", "en", "ja", "es", "de"}`，无法识别时回退 `"zh-CN"`。
   - `normalize_currency(code: str | None) -> str | None`：校验是否为合法 3 位大写 ISO-4217 字母码（`^[A-Z]{3}$`），内置与客户端一致的 24 种货币元数据（`symbol`、`decimals`）；未列入内置表但合法的 3 位代码按 `(code + " ", decimals=2)` 安全兜底。
   - `format_money(cents: int, currency_code: str = "CNY", with_symbol: bool = True) -> str`：统一替换 `ai_service.py`、`split_service.py`、`analytics_service.py` 中硬编码的 `¥` 与 `_format_yuan`，按 `×100` 定标及 `decimals`（0 或 2）精确整型格式化。
2. **数据库与迁移（`models.py` + `database.py`）**：
   - `Transaction` 模型增加 `currency: Mapped[str | None] = mapped_column(String(8), index=True, nullable=True, default=None)`。
   - `database.py` 新增 `_migrate_transactions_currency(engine)` 并在 `init_db()` 中幂等执行：`ALTER TABLE transactions ADD COLUMN currency VARCHAR(8) DEFAULT NULL` + 索引（或依赖 `user_id`/`occurred_at` 组合过滤）。
3. **账单 API（`schemas/bills.py` + `api/bills.py`）**：
   - `BillOut` 增加 `currency: str | None = None`。
   - `BillCreateRequest` 增加可选 `currency: str | None = None`（校验空串归 `None`、合法 3 字母大写码；非法码返回 422）。
   - `BillPatchRequest` 增加 `currency: str | None = None`；利用 Pydantic v2 `payload.model_fields_set` 区分「未传 `currency`（不修改）」与「显式传 `"currency": null`（清回跟随默认货币）」；同时兼容可选 `clear_currency: bool = False` 便于 Retrofit Gson（默认不序列化 `null`）安全把单笔币种切回默认！
   - `export_bills` CSV 导出保持既有稳定表头（向后兼容既有测试与 `bill_parser.py`），在末尾追加 `币种` 列：仅当单笔账单显式锁定币种时写入 ISO 代码（如 `USD`），跟随默认货币的账单（`currency = None`）留空串；同步扩展 `bill_parser.py` 识别可选 `币种` / `currency` 列，确保轻账校园导出的 CSV 在任意语言下「导出再导入」或 AI 文件分析时均不报 400 且精确还原 `NULL` vs 独立币种语义（微信/支付宝导出无此列，继续写入 `NULL`）。
4. **默认预算、月度与周期洞察（`schemas/analytics.py` + `api/bills.py` + `api/analytics.py` + `services/analytics_service.py`）**：
   - `GET /api/v1/budget` 与 `analytics_service._resolve_budget_limit` 读取 `X-Default-Currency`（默认 `"CNY"` → `150,000`），用户尚未设置月预算时按该币种的 `default_budget_cents` 返回合理默认上限；IQR 异常最低阈值同步读取该币种的 `anomaly_floor_cents`（`CNY` 保持 `10,000`，所有既有后端单测零回归）。
   - 新增输出模型 `OtherCurrencyTotalOut(currency: str, expense_cents: int, income_cents: int, count: int)`。
   - `MonthlyAnalyticsOut` 与 `PeriodAnalyticsOut` 均增加：
     - `default_currency: str = "CNY"`
     - `other_currency_totals: list[OtherCurrencyTotalOut] = Field(default_factory=list)`
   - `/api/v1/analytics/monthly` 与 `/api/v1/analytics/period` 接收可选查询参数 `default_currency: str | None = None`（未传时读取 `X-Default-Currency` 请求头，仍未传回退 `"CNY"`）与 `Accept-Language` 请求头。
   - 聚合逻辑：先把该时段全部 `transactions` 按 `(tx.currency is None or tx.currency == default_currency)` 分流：
     - **主币种集合**：进入全部既有统计（总收支、预算、环比、分类占比、每日趋势、拿铁因子、IQR 异常、月底结余预测、分类子预算、高频商户、最大单笔）；
     - **异币种集合**：按 `tx.currency` 分组汇总 `expense_cents`、`income_cents`、`count` 写入 `other_currency_totals`（按支出降序排列），**绝不混入主币种总额与预算计算**。
   - `anomalies[].reason`、`forecast.note` 与 `period_label` 根据 `locale` 和 `default_currency` 输出对应语言与货币格式。
5. **AI 消费顾问（`api/ai.py` + `services/ai_service.py`）**：
   - `analyze_month`、`analyze_period`、`analyze_exported_file` 读取 `Accept-Language` 与 `X-Default-Currency`。
   - `build_ai_context` 写入 `currency_code`、`currency_symbol`、`currency_decimals` 与 `other_currency_totals`（同时在统计阶段已按 `default_currency` 过滤主数据，避免把异币种金额混算进传给大模型的摘要）。
   - `build_ai_messages` 系统提示词显式指定输出语言（含港澳/台湾繁体用词要求）与货币符号格式（例如 `decimals == 0` 时不带 `.00`），要求整份 Markdown 报告严格以该语言撰写。
   - `build_offline_fallback_report` 与 `_default_report_title` 按 8 种语言模板化输出，金额统一调用 `format_money(..., currency_code)`。
6. **分账精度守恒与群发结算文案（`api/splits.py` + `services/split_service.py`）**：
   - `calculate_bill_shares` 增加可选参数 `step_cents: int = 1`（默认 `1`，所有 2 位小数币种与既有单测零变化）；当请求头 `X-Default-Currency` 为 0 位小数币种（`JPY`/`KRW`/`VND`/`IDR`）时传入 `step_cents = 100`，按 `100` 分（1 整主单位）步长执行最大余数法分配——例如 `JP¥1,000` 3 人平摊输出 `33,400 / 33,300 / 33,300`（`JP¥334 + JP¥333 + JP¥333 = JP¥1,000`），既严格守恒不丢 1 日元，也保证同步到个人账本时仍为合法整数日元。
   - `GET /api/v1/splits/groups/{id}/settlement` 读取 `Accept-Language` 与 `X-Default-Currency`，`compute_group_settlement` 按对应 `step_cents` 计算并以选定语言和货币格式生成 `share_text`。
7. **认证人机验证静态页（`backend/app/static/captcha.html` + `CaptchaChallengeSheet.kt`）**：
   - 客户端打开人机验证页时自动附加 `?lang=<appLanguage>` 参数；`captcha.html` 内置 8 语提示字典（加载中、二次滑块提示、网络异常等），并将 `initAliyunCaptcha` 的 `language` 参数映射至阿里云验证码 2.0 官方支持语言码（`zh-CN → "cn"`、`zh-HK/zh-MO/zh-TW → "tw"`、其余 → `"en"`）。
8. **客户端请求头自动注入（`NetworkClient.kt`）**：
   - 新增 `LocaleAndCurrencyInterceptor`，每次请求实时读取 `prefs.appLanguage`（未设回退 `"zh-CN"`）和 `prefs.defaultCurrencyCode`（默认 `"CNY"`），注入 `Accept-Language` 与 `X-Default-Currency` 请求头。

---

## 6. 留给实施阶段（Builder）决定的细节

以下细节不影响产品行为与接口契约，交由实施计划与开发阶段按工程最佳实践决定：
- `strings.xml` 具体按模块分段注释与 key 命名规范（如 `auth_*`、`dashboard_*`、`bills_*`、`splits_*`、`ai_*`、`settings_*`、`legal_*`、`cat_*`、`currency_name_*`），以及是否用脚本辅助校验 8 套 `strings.xml` 的 key 完整度与占位符（`%1$s` / `%1$d`）一致性。
- 74 个 Android Kotlin 文件的抽离分批顺序（建议按“基础设施与目录 → 启动与协议 → 主导航与设置 → 洞察与小组件 → 账单与手动多货币 → 分账/规划/AI/通知”切片实施并逐批验证）。
- `CurrencyPickerSheet` 中 24 种货币的搜索拼音/英文别名细节与分组排序微调。
- 后端 `i18n.py` 内部文案字典的组织方式（单模块常量字典或拆子模块）以及自动化测试的颗粒度拆分。
- Android DTO 从 `Int` 升级 `Long` 时，哪些内部组件直接改 `Long`、哪些保留 `Int` 兼容重载以最小化测试改动。
