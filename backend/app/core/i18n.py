"""多语言（8 地区）与多货币（24 国/地区）统一工具模块（零外部依赖，全整型金额定标）。"""

from __future__ import annotations

import re
from dataclasses import dataclass

SUPPORTED_LOCALES: tuple[str, ...] = (
    "zh-CN",
    "zh-HK",
    "zh-MO",
    "zh-TW",
    "en",
    "ja",
    "es",
    "de",
)

DEFAULT_LOCALE = "zh-CN"
DEFAULT_CURRENCY = "CNY"

_ISO_CURRENCY_RE = re.compile(r"^[A-Z]{3}$")


@dataclass(frozen=True, slots=True)
class CurrencyMeta:
    """单个币种的符号、小数位与学生场景合理默认阈值（均以 主单位×100 定标）。"""

    code: str
    symbol: str
    decimals: int
    default_budget_cents: int
    anomaly_floor_cents: int


CURRENCY_CATALOG: dict[str, CurrencyMeta] = {
    # 常用 10 种
    "CNY": CurrencyMeta("CNY", "¥", 2, 150_000, 10_000),
    "HKD": CurrencyMeta("HKD", "HK$", 2, 300_000, 20_000),
    "MOP": CurrencyMeta("MOP", "MOP$", 2, 300_000, 20_000),
    "TWD": CurrencyMeta("TWD", "NT$", 2, 1_000_000, 50_000),
    "USD": CurrencyMeta("USD", "$", 2, 50_000, 3_000),
    "EUR": CurrencyMeta("EUR", "€", 2, 50_000, 3_000),
    "JPY": CurrencyMeta("JPY", "JP¥", 0, 5_000_000, 300_000),
    "GBP": CurrencyMeta("GBP", "£", 2, 40_000, 2_500),
    "KRW": CurrencyMeta("KRW", "₩", 0, 50_000_000, 3_000_000),
    "SGD": CurrencyMeta("SGD", "S$", 2, 60_000, 3_500),
    # 更多国家与地区 14 种
    "AUD": CurrencyMeta("AUD", "A$", 2, 70_000, 4_000),
    "CAD": CurrencyMeta("CAD", "C$", 2, 70_000, 4_000),
    "CHF": CurrencyMeta("CHF", "CHF ", 2, 50_000, 3_000),
    "NZD": CurrencyMeta("NZD", "NZ$", 2, 75_000, 4_500),
    "MYR": CurrencyMeta("MYR", "RM", 2, 150_000, 10_000),
    "THB": CurrencyMeta("THB", "฿", 2, 1_000_000, 60_000),
    "VND": CurrencyMeta("VND", "₫", 0, 500_000_000, 30_000_000),
    "IDR": CurrencyMeta("IDR", "Rp", 0, 300_000_000, 20_000_000),
    "PHP": CurrencyMeta("PHP", "₱", 2, 1_500_000, 100_000),
    "INR": CurrencyMeta("INR", "₹", 2, 1_500_000, 100_000),
    "RUB": CurrencyMeta("RUB", "₽", 2, 2_500_000, 150_000),
    "MXN": CurrencyMeta("MXN", "MX$", 2, 800_000, 50_000),
    "BRL": CurrencyMeta("BRL", "R$", 2, 200_000, 15_000),
    "SEK": CurrencyMeta("SEK", "kr ", 2, 500_000, 30_000),
}


def resolve_locale(accept_language: str | None) -> str:
    """解析 Accept-Language / 显式语言 tag 到受支持的 8 个地区语言之一。"""
    if not accept_language or not accept_language.strip():
        return DEFAULT_LOCALE

    for raw_part in accept_language.split(","):
        token = raw_part.split(";", 1)[0].strip().replace("_", "-").lower()
        if not token:
            continue
        if token in {"zh-hk", "zh-hant-hk"}:
            return "zh-HK"
        if token in {"zh-mo", "zh-hant-mo"}:
            return "zh-MO"
        if token in {"zh-tw", "zh-hant-tw", "zh-hant"}:
            return "zh-TW"
        if token.startswith("zh"):
            return "zh-CN"
        if token.startswith("en"):
            return "en"
        if token.startswith("ja"):
            return "ja"
        if token.startswith("es"):
            return "es"
        if token.startswith("de"):
            return "de"

    return DEFAULT_LOCALE


def normalize_currency(code: str | None, *, allow_none: bool = True) -> str | None:
    """规范化 ISO-4217 3 位大写币种码；非法输入抛 ValueError。"""
    if code is None:
        return None if allow_none else DEFAULT_CURRENCY
    cleaned = str(code).strip().upper()
    if not cleaned:
        return None if allow_none else DEFAULT_CURRENCY
    if not _ISO_CURRENCY_RE.match(cleaned):
        raise ValueError("货币代码需为 3 位大写字母（如 CNY、USD、JPY）")
    return cleaned


def resolve_default_currency(
    explicit: str | None = None,
    header_value: str | None = None,
) -> str:
    """优先使用查询参数，再回退 X-Default-Currency 请求头，最后回退 CNY。"""
    for candidate in (explicit, header_value):
        if candidate is None:
            continue
        cleaned = str(candidate).strip().upper()
        if cleaned and _ISO_CURRENCY_RE.match(cleaned):
            return cleaned
    return DEFAULT_CURRENCY


def get_currency_meta(code: str | None) -> CurrencyMeta:
    """返回指定币种元数据；未知合法 3 位码以 `CODE ` + 2 位小数兜底。"""
    resolved = resolve_default_currency(explicit=code)
    meta = CURRENCY_CATALOG.get(resolved)
    if meta is not None:
        return meta
    return CurrencyMeta(
        code=resolved,
        symbol=f"{resolved} ",
        decimals=2,
        default_budget_cents=150_000,
        anomaly_floor_cents=10_000,
    )


def currency_step_cents(currency_code: str | None = DEFAULT_CURRENCY) -> int:
    """分账分配最小步长：0 位小数币种按 100 分（1 主单位），其余按 1 分。"""
    return 100 if get_currency_meta(currency_code).decimals == 0 else 1


def format_money(
    cents: int,
    currency_code: str | None = DEFAULT_CURRENCY,
    *,
    with_symbol: bool = True,
    with_grouping: bool = False,
) -> str:
    """纯整数定标（主单位×100）格式化金额，零浮点误差。"""
    meta = get_currency_meta(currency_code)
    value = int(cents)
    sign = "-" if value < 0 else ""
    abs_val = abs(value)
    if meta.decimals == 0:
        # HALF_UP 四舍五入到整主单位，防止旧 2 位小数账单切换 0 位小数币种时截断
        major = (abs_val + 50) // 100
        body = f"{major:,}" if with_grouping else str(major)
    else:
        major = abs_val // 100
        minor = abs_val % 100
        major_text = f"{major:,}" if with_grouping else str(major)
        body = f"{major_text}.{minor:02d}"
    return f"{sign}{meta.symbol}{body}" if with_symbol else f"{sign}{body}"


# ---------------------------------------------------------------------------
# 多语言文案模板（洞察 / 分账群发 / AI 消费顾问）
# ---------------------------------------------------------------------------

_LANGUAGE_DIRECTIVES: dict[str, str] = {
    "zh-CN": "请全部使用自然流畅的简体中文撰写报告。",
    "zh-HK": "請全部使用香港日常書面繁體中文撰寫報告（使用「賬單」「外賣」「預算」「分賬」「記賬」等香港習慣用語）。",
    "zh-MO": "請全部使用澳門日常書面繁體中文撰寫報告（使用「賬單」「外賣」「預算」「分賬」「記賬」等澳門習慣用語）。",
    "zh-TW": "請全部使用台灣標準繁體中文撰寫報告（使用「帳單」「外送」「預算」「分帳」「記帳」等台灣習慣用語）。",
    "en": "Write the entire report in clear, natural English tailored for university students.",
    "ja": "レポート全体は日本の大学生向けの自然で丁寧な日本語（です・ます調）で作成してください。",
    "es": "Redacta todo el informe en español natural y claro, pensado para estudiantes universitarios.",
    "de": "Verfasse den gesamten Bericht in klarem, natürlichem Deutsch für Studierende.",
}


def ai_language_directive(locale: str) -> str:
    return _LANGUAGE_DIRECTIVES.get(locale, _LANGUAGE_DIRECTIVES[DEFAULT_LOCALE])


def format_anomaly_reason(
    threshold_cents: int,
    *,
    locale: str = DEFAULT_LOCALE,
    currency_code: str = DEFAULT_CURRENCY,
) -> str:
    amount = format_money(threshold_cents, currency_code)
    templates = {
        "zh-CN": f"单笔高于本月常规消费上限（IQR 阈值 {amount}）",
        "zh-HK": f"單筆高於本月常規消費上限（IQR 閾值 {amount}）",
        "zh-MO": f"單筆高於本月常規消費上限（IQR 閾值 {amount}）",
        "zh-TW": f"單筆高於本月常規消費上限（IQR 閾值 {amount}）",
        "en": f"Single expense exceeds typical monthly threshold (IQR {amount})",
        "ja": f"1件の支出が今月の通常上限（IQR基準 {amount}）を超えています",
        "es": f"Gasto superior al límite habitual del mes (umbral IQR {amount})",
        "de": f"Einzelausgabe über dem üblichen Monatslimit (IQR-Schwelle {amount})",
    }
    return templates.get(locale, templates[DEFAULT_LOCALE])


def format_forecast_note(
    kind: str,
    *,
    locale: str = DEFAULT_LOCALE,
    passed_days: int = 0,
    total_days: int = 30,
) -> str:
    table: dict[str, dict[str, str]] = {
        "historical": {
            "zh-CN": "该月已结束，直接展示实际月度收支结果。",
            "zh-HK": "該月已結束，直接顯示實際月度收支結果。",
            "zh-MO": "該月已結束，直接顯示實際月度收支結果。",
            "zh-TW": "該月已結束，直接顯示實際月度收支結果。",
            "en": "This month has ended; showing actual monthly totals.",
            "ja": "この月は終了しているため、実際の月間収支を表示しています。",
            "es": "Este mes ya terminó; se muestran los totales reales.",
            "de": "Dieser Monat ist abgeschlossen; es werden die Ist-Werte angezeigt.",
        },
        "future": {
            "zh-CN": "该月尚未开始，暂以预算基准作为保守预估。",
            "zh-HK": "該月尚未開始，暫以預算基準作保守預估。",
            "zh-MO": "該月尚未開始，暫以預算基準作保守預估。",
            "zh-TW": "該月尚未開始，暫以預算基準作為保守預估。",
            "en": "This month has not started yet; using your budget as a baseline estimate.",
            "ja": "この月はまだ始まっていないため、予算基準で控えめに試算しています。",
            "es": "Este mes aún no comienza; se usa tu presupuesto como estimación base.",
            "de": "Dieser Monat hat noch nicht begonnen; Schätzung basiert auf dem Budget.",
        },
        "early": {
            "zh-CN": "月初样本较少，结合参考日均保守估算",
            "zh-HK": f"本月僅過 {passed_days} 天，結合上月日均與預算作保守估算。",
            "zh-MO": f"本月僅過 {passed_days} 天，結合上月日均與預算作保守估算。",
            "zh-TW": f"本月僅過 {passed_days} 天，結合上月日均與預算做保守估算。",
            "en": f"Only {passed_days} days into the month; conservative estimate using last month and budget.",
            "ja": f"今月はまだ{passed_days}日目のため、先月の日平均と予算から控えめに予測しています。",
            "es": f"Solo han pasado {passed_days} días; estimación conservadora con el mes anterior y el presupuesto.",
            "de": f"Erst {passed_days} Tage im Monat vergangen; konservative Schätzung aus Vormonat und Budget.",
        },
        "model": {
            "zh-CN": f"已基于前 {passed_days}/{total_days} 天累计消费曲线（Ridge + 线性融合）推算月底结余。",
            "zh-HK": f"已基於前 {passed_days}/{total_days} 天累計消費曲線推算月底結餘。",
            "zh-MO": f"已基於前 {passed_days}/{total_days} 天累計消費曲線推算月底結餘。",
            "zh-TW": f"已依據前 {passed_days}/{total_days} 天累計消費曲線推算月底結餘。",
            "en": f"Projected from spending pace over {passed_days}/{total_days} days (Ridge + linear blend).",
            "ja": f"{passed_days}/{total_days}日間の支出推移から月末残高を予測しています。",
            "es": f"Proyección basada en tu ritmo de gasto en {passed_days}/{total_days} días.",
            "de": f"Prognose anhand des Ausgabentempos nach {passed_days}/{total_days} Tagen.",
        },
    }
    group = table.get(kind, table["model"])
    return group.get(locale, group[DEFAULT_LOCALE])


def format_period_label(
    period_type: str,
    year: int,
    semester: str | None = None,
    *,
    locale: str = DEFAULT_LOCALE,
) -> str:
    if period_type == "year":
        return {
            "zh-CN": f"{year}年度",
            "zh-HK": f"{year}年度",
            "zh-MO": f"{year}年度",
            "zh-TW": f"{year}年度",
            "en": f"Year {year}",
            "ja": f"{year}年",
            "es": f"Año {year}",
            "de": f"Jahr {year}",
        }.get(locale, f"{year}年度")

    if semester == "spring":
        return {
            "zh-CN": f"{year}年春季学期",
            "zh-HK": f"{year}年春季學期",
            "zh-MO": f"{year}年春季學期",
            "zh-TW": f"{year}年春季學期",
            "en": f"Spring {year}",
            "ja": f"{year}年 春学期",
            "es": f"Primavera {year}",
            "de": f"Sommersemester {year}",
        }.get(locale, f"{year}年春季学期")

    return {
        "zh-CN": f"{year}年秋季学期",
        "zh-HK": f"{year}年秋季學期",
        "zh-MO": f"{year}年秋季學期",
        "zh-TW": f"{year}年秋季學期",
        "en": f"Fall {year}",
        "ja": f"{year}年 秋学期",
        "es": f"Otoño {year}",
        "de": f"Wintersemester {year}",
    }.get(locale, f"{year}年秋季学期")


def format_split_share_text(
    *,
    group_name: str,
    bill_count: int,
    unsettled_total_cents: int,
    transfers: list[tuple[str, str, int]],
    naive_transfer_count: int,
    locale: str = DEFAULT_LOCALE,
    currency_code: str = DEFAULT_CURRENCY,
) -> str:
    """按用户语言与当前默认货币生成宿舍/群组 AA 清账分享文本。"""
    total_str = format_money(unsettled_total_cents, currency_code)

    headers = {
        "zh-CN": f"【{group_name}】本期未结清账单 {bill_count} 笔，合计 {total_str}",
        "zh-HK": f"【{group_name}】本期未結清賬單 {bill_count} 筆，合計 {total_str}",
        "zh-MO": f"【{group_name}】本期未結清賬單 {bill_count} 筆，合計 {total_str}",
        "zh-TW": f"【{group_name}】本期未結清帳單 {bill_count} 筆，合計 {total_str}",
        "en": f"[{group_name}] {bill_count} unsettled bills · Total {total_str}",
        "ja": f"【{group_name}】未精算 {bill_count} 件・合計 {total_str}",
        "es": f"[{group_name}] {bill_count} cuentas pendientes · Total {total_str}",
        "de": f"[{group_name}] {bill_count} offene Posten · Gesamt {total_str}",
    }
    subheaders = {
        "zh-CN": f"优化前 {naive_transfer_count} 笔，优化后 {len(transfers)} 笔：",
        "zh-HK": f"優化前 {naive_transfer_count} 筆，優化後 {len(transfers)} 筆：",
        "zh-MO": f"優化前 {naive_transfer_count} 筆，優化後 {len(transfers)} 筆：",
        "zh-TW": f"最佳化前 {naive_transfer_count} 筆，最佳化後 {len(transfers)} 筆：",
        "en": f"Minimum transfers ({naive_transfer_count} → {len(transfers)}):",
        "ja": f"最小送金プラン（{naive_transfer_count}件 → {len(transfers)}件に最適化）：",
        "es": f"Plan de transferencias mínimas ({naive_transfer_count} → {len(transfers)}):",
        "de": f"Minimale Überweisungen ({naive_transfer_count} → {len(transfers)}):",
    }
    lines = [
        headers.get(locale, headers[DEFAULT_LOCALE]),
        subheaders.get(locale, subheaders[DEFAULT_LOCALE]),
    ]
    if not transfers:
        settled_line = {
            "zh-CN": "本期已全部结清",
            "zh-HK": "本期已全部結清",
            "zh-MO": "本期已全部結清",
            "zh-TW": "本期已全部結清",
            "en": "All settled for this period.",
            "ja": "今期はすべて精算済みです。",
            "es": "Todo saldado para este período.",
            "de": "Alles für diesen Zeitraum ausgeglichen.",
        }
        lines.append(settled_line.get(locale, settled_line[DEFAULT_LOCALE]))
        return "\n".join(lines)

    sep = "：" if locale in {"zh-CN", "zh-HK", "zh-MO", "zh-TW", "ja"} else ": "
    for from_member, to_member, amount_cents in transfers:
        lines.append(
            f"• {from_member} → {to_member}{sep}{format_money(amount_cents, currency_code)}"
        )
    return "\n".join(lines)


def default_ai_report_title(year_month: str, *, locale: str = DEFAULT_LOCALE) -> str:
    return {
        "zh-CN": f"{year_month} 消费复盘",
        "zh-HK": f"{year_month} 消費覆盤",
        "zh-MO": f"{year_month} 消費覆盤",
        "zh-TW": f"{year_month} 消費復盤",
        "en": f"{year_month} Spending Review",
        "ja": f"{year_month} 支出レビュー",
        "es": f"Resumen de gastos {year_month}",
        "de": f"Ausgabenrückblick {year_month}",
    }.get(locale, f"{year_month} 消费复盘")
