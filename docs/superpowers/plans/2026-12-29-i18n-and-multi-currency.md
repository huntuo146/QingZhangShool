# 轻账校园多语言本地化与多货币支持（v1.4）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为轻账校园落地 8 个地区语言（简中、港/澳/台繁中、英、日、西、德）全端 UI 与协议本地化、24 国/地区货币支持（规则 A：默认货币沿用 + 手动记账单笔可选独立货币 + 洞察防错加），以及后端 AI 报告、分账结算文案、洞察文案与验证码页同步本地化，并推送 GitHub Actions 完成 `v1.4` 云构建。

**Architecture:** 采用方案 A——Android 端使用标准 `res/values-*` 资源配合 `MainActivity.attachBaseContext()` + Compose 顶层 `LocalContext` / `LocalAppCurrency` / `LocalAppLanguage` 透传（不引入 `AppCompat`），全局金额采用 `主单位 × 100` 固定定标与 `Long` 安全运算；后端新增零依赖 `app/core/i18n.py`、`transactions.currency` 可空列无损迁移，并按 `Accept-Language` / `X-Default-Currency` 请求头驱动洞察分流、零小数分账步长、AI 报告与分账文案。

**Tech Stack:** Python 3.12 + FastAPI + SQLAlchemy 2.0 + SQLite + pytest；Android Kotlin + Jetpack Compose (Material 3) + Retrofit/OkHttp + JUnit 4 + GitHub Actions。

**Spec:** [2026-12-29-i18n-and-multi-currency-design.md](file:///d:/ai/QingZhangShool/docs/superpowers/specs/2026-12-29-i18n-and-multi-currency-design.md)

## Global Constraints

- **金额固定定标**：全链路 `*_cents` 统一为 `主单位 × 100` 整型（`Long` / SQLite `INTEGER`），严禁 `Float`/`Double` 运算；`CNY` 用 `¥`，`JPY` 用 `JP¥`。
- **8 个语言/地区入口**：`zh-CN` (`CNY`), `zh-HK` (`HKD`), `zh-MO` (`MOP`), `zh-TW` (`TWD`), `en` (`USD`), `ja` (`JPY`), `es` (`EUR`), `de` (`EUR`)；港澳繁中与台湾繁中严格区分用词。
- **24 国/地区货币目录**：常用 10 种（`CNY/HKD/MOP/TWD/USD/EUR/JPY/GBP/KRW/SGD`）+ 更多 14 种（`AUD/CAD/CHF/NZD/MYR/THB/VND/IDR/PHP/INR/RUB/MXN/BRL/SEK`），含每币种默认月预算、IQR 下限与两档快捷筛选阈值。
- **零侵入老用户与旧版兼容**：不引入 `AppCompat`；已同意协议的老用户升级静默保持 `zh-CN` + `CNY`；后端 API 默认值完全兼容 `v1.3` 客户端，绝不提交 `docs/*.pptx`。
- **排版防溢出**：沿用 `LedgerTheme` + `AdaptiveLayout`，底栏/按钮/双列行做好 `weight(1f)` + `maxLines = 1` + `Ellipsis`，`HeroAmountText` 自动降字号扩至 `40 → 36 → 32 → 28sp`。

## Review Focus

1. **2 位小数与 0 位小数互切无 100 倍漂移**：`5000L` 在 `CNY` 显示 `¥50.00`、切 `JPY` 显示 `JP¥50`、切回 `CNY` 仍是 `¥50.00`；`JPY` 输入 `"800.5"` 被拒、`"800"` 存 `80000L`（Task 4 单测覆盖）。
2. **零小数分账守恒与个人同步**：`X-Default-Currency: JPY` 下 `JP¥1,000` 3 人平摊得 `33400 / 33300 / 33300`（`JP¥334 + 333 + 333 = JP¥1,000`），同步个人账本可无损再编辑（Task 3 单测覆盖）。
3. **跨币种不混加 & 切默认币种动态重分流**：同月 `currency=None`（`5000`）与 `currency="USD"`（`1000`）在 `CNY` 下主支出=`5000`、异币种含 `USD 1000`；切 `X-Default-Currency: USD` 后两者同入 `USD` 主支出=`6000`、异币种为空（Task 3 单测覆盖）。
4. **多币种 CSV 导出再导入闭环**：导出保留稳定表头 + 末尾 `币种` 列（跟随默认留空、锁定写 ISO 码），在任意 `Accept-Language` 下回导不报 400 且精确还原 `NULL` vs `"USD"`（Task 2 单测覆盖）。
5. **8 套 `strings.xml` 完整性与非 Compose 本地化**：脚本验证 8 套 XML 合法转义、key 100% 对齐、占位符 `%1$s`/`%1$d` 匹配、代码中零悬空 `R.string.*`；小组件/通知/更新器均通过 `LocaleContextHelper.wrap` 读取资源（Task 6 & Task 8 校验覆盖）。

---

### Task 1: 后端 `i18n` 与多货币基础模块 + `transactions.currency` 无损迁移

**Files:**
- Create: `backend/app/core/i18n.py`
- Modify: `backend/app/db/models.py`
- Modify: `backend/app/db/database.py`
- Test: `backend/tests/test_i18n_and_currency.py`

**Interfaces:**
- Produces in `backend/app/core/i18n.py`:
  - `SUPPORTED_LOCALES: tuple[str, ...]`
  - `CurrencyMeta(code: str, symbol: str, decimals: int, default_budget_cents: int, anomaly_floor_cents: int)`
  - `resolve_locale(accept_language: str | None) -> str`
  - `normalize_currency(code: str | None, allow_none: bool = True) -> str | None`
  - `get_currency_meta(code: str | None) -> CurrencyMeta`
  - `format_money(cents: int, currency_code: str = "CNY", with_symbol: bool = True) -> str`
  - `currency_step_cents(currency_code: str = "CNY") -> int`（0 位小数返回 `100`，其余返回 `1`）
- Produces in `models.py`: `Transaction.currency: Mapped[str | None]`
- Produces in `database.py`: `_migrate_transactions_currency(engine: Engine) -> None`

- [ ] **Step 1**: 在 `backend/tests/test_i18n_and_currency.py` 编写 `resolve_locale`、`normalize_currency`、`format_money`（含 `CNY`/`JPY`/`VND`/`USD` 整数与负值/舍入）与 `_migrate_transactions_currency` 幂等迁移测试。
- [ ] **Step 2**: 实现 `backend/app/core/i18n.py`，在 `models.py` 为 `Transaction` 增加可空 `currency` 列，并在 `database.py` 的 `init_db` 中挂载 `_migrate_transactions_currency`。
- [ ] **Step 3**: 运行 `pytest backend/tests/test_i18n_and_currency.py backend/tests/test_migration.py -q` 验证通过。

---

### Task 2: 后端账单单笔货币、CSV 导出回导与按币种默认预算

**Files:**
- Modify: `backend/app/schemas/bills.py`
- Modify: `backend/app/api/bills.py`
- Modify: `backend/app/services/bill_parser.py`
- Test: `backend/tests/test_i18n_and_currency.py`

**Interfaces:**
- Consumes: `app.core.i18n.{normalize_currency, get_currency_meta, format_money}`
- Produces:
  - `BillOut.currency: str | None = None`
  - `BillCreateRequest.currency: str | None = None`
  - `BillPatchRequest.currency: str | None = None`, `clear_currency: bool = False`
  - `ParsedRecord.currency: str | None = None`
  - `GET /api/v1/budget` 读取 `X-Default-Currency` 返回对应币种默认月预算

- [ ] **Step 1**: 编写单笔 `currency` 创建/修改/`clear_currency=True` 清回 `NULL`、非法币种 422、CSV 导出带 `币种` 列并回导还原 `NULL` vs `"USD"`、`GET /api/v1/budget` 按 `X-Default-Currency` 返回默认预算的测试。
- [ ] **Step 2**: 更新 `schemas/bills.py`、`api/bills.py`（创建、编辑、导出、预算默认额）与 `services/bill_parser.py`（解析可选 `币种`/`currency` 列并透传到入库）。
- [ ] **Step 3**: 运行 `pytest backend/tests/test_i18n_and_currency.py backend/tests/test_bills.py backend/tests/test_v3_bills.py -q` 确认全绿。

---

### Task 3: 后端洞察防错加、AI 顾问多语言/多货币、零小数分账守恒与 `captcha.html` 本地化

**Files:**
- Modify: `backend/app/core/i18n.py`（补齐洞察、AI 离线报告、分账群发 8 语模板）
- Modify: `backend/app/schemas/analytics.py`, `backend/app/api/analytics.py`, `backend/app/services/analytics_service.py`
- Modify: `backend/app/api/ai.py`, `backend/app/services/ai_service.py`
- Modify: `backend/app/api/splits.py`, `backend/app/services/split_service.py`
- Modify: `backend/app/static/captcha.html`
- Test: `backend/tests/test_i18n_and_currency.py`

**Interfaces:**
- Produces:
  - `OtherCurrencyTotalOut(currency, expense_cents, income_cents, count)`
  - `MonthlyAnalyticsOut` & `PeriodAnalyticsOut`: `default_currency: str`, `other_currency_totals: list[OtherCurrencyTotalOut]`
  - `calculate_bill_shares(..., step_cents: int = 1)`
  - `compute_group_settlement(..., locale: str = "zh-CN", currency_code: str = "CNY")`
  - `build_ai_messages(..., locale: str = "zh-CN", currency_code: str = "CNY")` & `build_offline_fallback_report(..., locale: str = "zh-CN", currency_code: str = "CNY")`

- [ ] **Step 1**: 在 `test_i18n_and_currency.py` 补充洞察跨币种隔离与切换重分流、AI 在线 Prompt 语言指令与 8 语离线报告、`JPY` 3 人分账 `1000` 守恒与日/英/繁中 `share_text`、`captcha.html` 多语言字典检查测试。
- [ ] **Step 2**: 实现 `analytics_service.py` / `api/analytics.py`、`ai_service.py` / `api/ai.py`、`split_service.py` / `api/splits.py` 与 `backend/app/static/captcha.html`（读取 `?lang=` 并映射 `cn`/`tw`/`en`）。
- [ ] **Step 3**: 运行全量本地后端测试 `pytest backend/tests -q --ignore=backend/tests/test_ocr.py` 确认 100% 通过。

---

### Task 4: Android 多语言与多货币核心基础设施（纯 Kotlin + Theme + Network + MainActivity）

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/core/LocaleCatalog.kt`
- Create: `android/app/src/main/java/com/campusledger/app/core/LocaleContextHelper.kt`
- Create: `android/app/src/main/java/com/campusledger/app/core/CurrencyCatalog.kt`
- Create: `android/app/src/main/java/com/campusledger/app/core/CategoryLocalization.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/core/MoneyFormat.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/core/AmountFormatter.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/core/SecurePrefs.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/NetworkClient.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/theme/LedgerColors.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/theme/Theme.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/components/AmountText.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/MainActivity.kt`
- Test: Create `android/app/src/test/java/com/campusledger/app/core/CurrencyAndLocaleCatalogTest.kt` + update `MoneyFormatTest.kt`, `AmountFormatterTest.kt`, `NetworkAuthInterceptorTest.kt`

**Interfaces:**
- Produces:
  - `LocaleCatalog.options`（8 项）、`resolveBestMatch(locale: Locale)`、`defaultCurrencyFor(tag: String)`
  - `CurrencyCatalog.all`（24 项）、`resolve(code: String?, fallback: CurrencySpec = CNY)`、`search(query: String, labelProvider)`
  - `MoneyFormat.parseAmountToCents(raw: String, currency: CurrencySpec = CurrencyCatalog.CNY): Long?`、`formatCents(cents: Long, currency: CurrencySpec = CurrencyCatalog.CNY, withSymbol: Boolean = true): String`
  - `AmountFormatter` 全部方法支持 `Long` + `currency: CurrencySpec`、`maskAmountsInText` 覆盖全部 24 种货币符号
  - `AppPreferences`: `appLanguage`, `defaultCurrencyCode`, `currencyManuallyOverridden`, `languageOnboardingCompleted`
  - `LedgerTheme.currency` (`LocalAppCurrency`) & `LedgerTheme.languageTag` (`LocalAppLanguage`)
  - `LocaleAndCurrencyInterceptor` 自动注入 `Accept-Language` 与 `X-Default-Currency`

- [ ] **Step 1**: 新建 `LocaleCatalog.kt`、`LocaleContextHelper.kt`、`CurrencyCatalog.kt`、`CategoryLocalization.kt`。
- [ ] **Step 2**: 升级 `MoneyFormat.kt`、`AmountFormatter.kt`、`SecurePrefs.kt`、`NetworkClient.kt`、`LedgerColors.kt`、`Theme.kt`、`AmountText.kt`、`MainActivity.kt`。
- [ ] **Step 3**: 编写 `CurrencyAndLocaleCatalogTest.kt` 并补强既有测试（含 2 位与 0 位小数互切、`VND`/`KRW` `Long` 范围、拦截器请求头测试）。

---

### Task 5: Android DTO / API / Repository 货币扩展与桌面小组件本地化

**Files:**
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/dto/BillDtos.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AnalyticsDtos.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/dto/SplitDtos.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AiDtos.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/repository/BillRepository.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/widget/WidgetSnapshotFormatter.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/widget/CampusLedgerWidgetProvider.kt`
- Test: Update `V3DtoAndRepositoryTest.kt`, `WidgetAndRecurringTest.kt`

- [ ] **Step 1**: 在 DTO 中加入 `currency` / `clearCurrency` / `defaultCurrency` / `otherCurrencyTotals`，并将可能受高面额币种影响的金额字段平滑升级为 `Long`（兼容既有辅助函数与测试）。
- [ ] **Step 2**: 更新 `BillRepository` 透传单笔币种与 `clearCurrency`；升级 `WidgetSnapshotFormatter` & `CampusLedgerWidgetProvider` 接收 `CurrencySpec` 与 `LocaleContextHelper.wrap` 本地化字符串。
- [ ] **Step 3**: 更新 `V3DtoAndRepositoryTest.kt` 与 `WidgetAndRecurringTest.kt`。

---

### Task 6: 8 套 Android `strings.xml` 资源体系与静态一致性校验脚本

**Files:**
- Modify: `android/app/src/main/res/values/strings.xml`
- Create: `android/app/src/main/res/values-zh-rHK/strings.xml`
- Create: `android/app/src/main/res/values-zh-rMO/strings.xml`
- Create: `android/app/src/main/res/values-zh-rTW/strings.xml`
- Create: `android/app/src/main/res/values-en/strings.xml`
- Create: `android/app/src/main/res/values-ja/strings.xml`
- Create: `android/app/src/main/res/values-es/strings.xml`
- Create: `android/app/src/main/res/values-de/strings.xml`
- Create: `scripts/verify_i18n_resources.py`

- [ ] **Step 1**: 按模块整理全部 UI、协议/隐私条款、权限、通知、更新、错误、24 币种名、预设分类名词条到 `values/strings.xml`（主基线）。
- [ ] **Step 2**: 编写高质量、地道且短词防溢出的其余 7 套 `values-*/strings.xml`（港澳繁中 / 台湾繁中严格区分用词，英/日/西/德符合原生消费 App 风格）。
- [ ] **Step 3**: 编写并运行 `scripts/verify_i18n_resources.py`，验证 8 套 XML 语法与转义（`\'` / `&amp;`）、100% key 一致性、占位符类型与序号匹配。

---

### Task 7: 首次启动语言弹窗、协议/权限、导航、认证与设置页改造

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/ui/components/LanguageAndCurrencyPickers.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/legal/LegalAndPermissionDialogs.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/auth/AuthScreen.kt`, `AuthViewModel.kt`, `AuthValidators.kt`, `CaptchaChallengeSheet.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/settings/SettingsScreen.kt`, `SettingsViewModel.kt`, `UpdateAvailableDialog.kt`

- [ ] **Step 1**: 实现 `LanguageOnboardingDialog`、`LanguagePickerSheet` 与可搜索的 `CurrencyPickerSheet`（严格沿用 `LedgerTheme` 2.0 圆角卡片与平板限宽居中）。
- [ ] **Step 2**: 接入 `AppNavHost` 首次启动顺序（新装先弹语言 → 协议 → 权限；老用户静默保持 `zh-CN`/`CNY`），在 `UserAgreementGateDialog` 右上角加语言切换胶囊并全量切换 `R.string.*`。
- [ ] **Step 3**: 本地化 `Auth*` 与 `CaptchaChallengeSheet`（透传 `?lang=`），在 `SettingsScreen` 「显示与偏好」加入「语言」与「默认货币」入口及自动联动/撤销 Snackbar 逻辑，同步刷新桌面小组件。

---

### Task 8: 账单多货币、洞察异币种提示及剩余全模块界面本地化与防溢出核查

**Files:**
- Modify: `android/app/src/main/java/com/campusledger/app/ui/bills/AddEditBillSheet.kt`, `BillsScreen.kt`, `BillsViewModel.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/dashboard/DashboardScreen.kt`, `DashboardViewModel.kt`, `PeriodSummaryContent.kt`, `CategoryBudgetSheet.kt`, `AnalyticsCharts.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitsScreen.kt`, `SplitsViewModel.kt`, `OcrReviewScreen.kt`, `SplitFormValidator.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/planning/RecurringBillsSheet.kt`, `RecurringBillsViewModel.kt`, `RecurringFormatters.kt`, `SavingsGoalsSheet.kt`, `SavingsGoalsViewModel.kt`, `PlanningFormatters.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/ai/AiAdvisorScreen.kt`, `AiViewModel.kt`, `AiPresets.kt`, `FileDesensitizePreviewDialog.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/ui/components/LedgerComponents.kt`, `LedgerTopBars.kt`, `MonthSwitcher.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/core/AppPermissions.kt`, `AppUpdateManager.kt`, `BillFileValidator.kt`, `ImageCompressor.kt`, `LedgerNotifier.kt`, `DailyReminderReceiver.kt`, `data/remote/ApiErrorParser.kt`

- [ ] **Step 1**: 在 `AddEditBillSheet` 加入货币胶囊与「跟随默认货币」切换；在 `BillsScreen` 按单笔有效币种展示、按币种分流日汇总、接入币种动态快捷筛选档位；在 `DashboardScreen` & `PeriodSummaryContent` 展示 `other_currency_totals` 轻提示条并映射预设分类名。
- [ ] **Step 2**: 全量本地化 Splits、Planning、AI 顾问、通用组件与 `core` 通知/权限/更新/错误解析器，并统一检查 `Row` 内 `weight(1f)` + `maxLines = 1` + `Ellipsis` 防溢出。
- [ ] **Step 3**: 运行 `python scripts/verify_i18n_resources.py` 核对 100% `R.string.*` 引用存在性、0 XML 错误，以及 Kotlin 静态导入/签名核查。

---

### Task 9: 升级版本号 `v1.4`、更新发布说明、安全审查并推送云构建

**Files:**
- Modify: `android/app/build.gradle.kts`（`versionCode = 20`, `versionName = "1.4"`）
- Modify: `RELEASE_NOTES.md`

- [ ] **Step 1**: 更新 `build.gradle.kts` 版本号与 `RELEASE_NOTES.md`（同步最新 `v1.4` 多语言与多货币发布说明）。
- [ ] **Step 2**: 运行全量后端 `pytest`、`verify_i18n_resources.py` 与敏感信息正则扫描；逐文件 `git add`（**严禁添加 `docs/*.pptx`**），提交并推送至 `origin main`。
- [ ] **Step 3**: 通过 GitHub API 追踪 `Backend CI` 与 `Android APK Build` 流水线直至均返回 `completed/success`（若有编译或测试报错立即修复重推），汇报 Release APK 下载入口。
