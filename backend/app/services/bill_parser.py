"""微信 / 支付宝 / 标准账单文件解析（纯函数 + 数据类）。"""

from __future__ import annotations

import codecs
import csv
import hashlib
import io
import re
from collections.abc import Iterable, Iterator
from dataclasses import dataclass
from datetime import date, datetime, timezone
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from pathlib import Path
from typing import Literal

BillSource = Literal["wechat", "alipay", "standard"]
BillDirection = Literal["expense", "income"]

_SUPPORTED_EXTENSIONS = {".csv", ".xlsx"}

_TIME_COLUMNS = (
    "交易时间",
    "交易创建时间",
    "付款时间",
    "时间",
    "occurred_at",
    "date",
    "交易日期",
    "日期",
)
_AMOUNT_COLUMNS = (
    "金额(元)",
    "金额（元）",
    "金额",
    "amount_cents",
    "amount",
)
_DIRECTION_COLUMNS = ("收/支", "收支", "方向", "direction")
_STATUS_COLUMNS = ("当前状态", "交易状态", "状态", "status")
_MERCHANT_COLUMNS = ("交易对方", "商户名称", "商户名", "商户", "商家", "merchant")
_ITEM_COLUMNS = ("商品名称", "商品说明", "商品名", "商品信息", "商品", "item_desc")
_NOTE_COLUMNS = ("备注", "note", "说明")
_EXTERNAL_ID_COLUMNS = ("交易单号", "交易订单号", "交易号", "订单号", "外部单号", "账单号", "external_id")
_HINT_COLUMNS = ("交易类型", "类型", "category", "分类")
_CURRENCY_COLUMNS = ("币种", "幣種", "货币", "貨幣", "currency", "currency_code")

_ISO_CURRENCY_RE = re.compile(r"^[A-Z]{3}$")

_REFUND_STATUS_MARKERS = (
    "已全额退款",
    "退款成功",
    "交易关闭",
    "已撤销",
)

_DATETIME_FORMATS = (
    "%Y-%m-%d %H:%M:%S",
    "%Y/%m/%d %H:%M:%S",
    "%Y-%m-%d %H:%M",
    "%Y/%m/%d %H:%M",
    "%Y-%m-%d",
    "%Y/%m/%d",
    "%Y%m%d%H%M%S",
)


@dataclass(slots=True)
class ParsedBillRow:
    """单条解析后的账单记录。"""

    occurred_at: datetime
    direction: BillDirection
    amount_cents: int
    merchant: str
    item_desc: str
    note: str
    external_id: str
    dedup_hash: str
    raw_category_hint: str = ""
    currency: str | None = None


@dataclass(slots=True)
class BillParseResult:
    """一次账单文件解析的完整结果。"""

    detected_source: BillSource
    header_lines: list[str]
    records: list[ParsedBillRow]
    skipped_count: int
    skipped_reasons: dict[str, int]


def _stringify_cell(value: object) -> str:
    """将 Excel 单元格值统一转成字符串。"""
    if value is None:
        return ""
    if isinstance(value, datetime):
        if value.tzinfo is None:
            return value.strftime("%Y-%m-%d %H:%M:%S")
        return value.isoformat()
    if isinstance(value, date):
        return value.strftime("%Y-%m-%d")
    if isinstance(value, float):
        text = repr(value)
        if text.endswith(".0"):
            text = text[:-2]
        return text
    return str(value)


def _cell(row: list[object], index: int | None) -> object:
    if index is None or index >= len(row):
        return ""
    return row[index]


def _clean_text(value: object) -> str:
    """去除制表符与前后空格（微信/支付宝导出常见脏字符）。"""
    return str(value).replace("\t", "").strip()


def _normalize_header(value: object) -> str:
    text = str(value or "").strip().lower()
    text = text.replace("（", "(").replace("）", ")")
    return re.sub(r"\s+", "", text)


def _is_time_header(text: str) -> bool:
    return bool(text) and ("时间" in text or text in {"occurred_at", "date", "交易日期", "日期"})


def _is_amount_header(text: str) -> bool:
    return bool(text) and ("金额" in text or text in {"amount", "amount_cents"})


def _decode_csv(content: bytes) -> str:
    """按 utf-8-sig → gb18030 → gbk 顺序探测解码。"""
    for encoding in ("utf-8-sig", "gb18030", "gbk"):
        try:
            return content.decode(encoding)
        except UnicodeDecodeError:
            continue
    raise ValueError("无法识别账单文件编码，请使用 UTF-8 或 GB18030/GBK")


def _detect_csv_encoding(file_path: Path) -> str:
    """按 64KB 分块增量校验编码（utf-8-sig → gb18030 → gbk），避免 50MB 一次性载入内存。"""
    for encoding in ("utf-8-sig", "gb18030", "gbk"):
        decoder = codecs.getincrementaldecoder(encoding)()
        try:
            with file_path.open("rb") as handle:
                while True:
                    chunk = handle.read(65536)
                    if not chunk:
                        break
                    decoder.decode(chunk, final=False)
                decoder.decode(b"", final=True)
            return encoding
        except UnicodeDecodeError:
            continue
    raise ValueError("无法识别账单文件编码，请使用 UTF-8 或 GB18030/GBK")


def _iter_csv_rows(content: bytes) -> Iterator[list[object]]:
    text = _decode_csv(content)
    for row in csv.reader(io.StringIO(text)):
        yield list(row)


def _parse_csv_from_path(file_path: Path) -> BillParseResult:
    encoding = _detect_csv_encoding(file_path)
    with file_path.open("r", encoding=encoding, newline="") as handle:
        return _parse_rows(list(row) for row in csv.reader(handle))


def _parse_xlsx_source(source: Path | io.BytesIO) -> BillParseResult:
    from openpyxl import load_workbook

    try:
        workbook = load_workbook(source, read_only=True, data_only=True)
    except Exception as exc:
        raise ValueError("无法读取 Excel 账单文件，文件可能已损坏") from exc

    try:
        if not workbook.worksheets:
            raise ValueError("Excel 账单中没有工作表")
        worksheet = workbook.worksheets[0]
        return _parse_rows(
            [_stringify_cell(value) for value in row]
            for row in worksheet.iter_rows(values_only=True)
        )
    except ValueError:
        raise
    except Exception as exc:
        raise ValueError("无法读取 Excel 账单文件，文件可能已损坏") from exc
    finally:
        workbook.close()


def _find_column(headers: list[object], candidates: tuple[str, ...]) -> int | None:
    """按精确匹配优先、包含匹配兜底的方式定位列下标。"""
    normalized = [_normalize_header(cell) for cell in headers]
    normalized_candidates = [_normalize_header(candidate) for candidate in candidates]

    for candidate in normalized_candidates:
        if not candidate:
            continue
        for index, header in enumerate(normalized):
            if header == candidate:
                return index

    for candidate in normalized_candidates:
        if not candidate:
            continue
        for index, header in enumerate(normalized):
            if candidate in header:
                return index
    return None


def _locate_header_index(rows: list[list[object]]) -> int | None:
    for index, row in enumerate(rows):
        normalized = [_normalize_header(cell) for cell in row]
        has_time = any(_is_time_header(cell) for cell in normalized)
        has_amount = any(_is_amount_header(cell) for cell in normalized)
        if has_time and has_amount:
            return index
    return None


def _extract_header_lines(rows: list[list[object]]) -> list[str]:
    lines: list[str] = []
    for row in rows:
        text = ",".join(_clean_text(cell) for cell in row if _clean_text(cell))
        if text:
            lines.append(text)
    return lines


def _detect_source(header_lines: list[str], headers: list[object]) -> BillSource:
    """依据头部说明与表头列名识别微信 / 支付宝 / 标准账单。"""
    haystack = " ".join(header_lines).lower()
    header_text = " ".join(_normalize_header(cell) for cell in headers)
    has_counterparty = "交易对方" in header_text

    if "微信支付" in haystack:
        return "wechat"
    if has_counterparty and "金额" in header_text and "当前状态" in header_text:
        return "wechat"
    if "支付宝" in haystack:
        return "alipay"
    if has_counterparty and "收/支" in header_text and ("交易状态" in header_text or "交易号" in header_text):
        return "alipay"
    return "standard"


def _resolve_direction(raw_direction: object, raw_amount: object) -> BillDirection | None:
    text = _clean_text(raw_direction)
    lowered = text.lower()
    if lowered in {"收入", "收", "入账", "转入", "income", "in"}:
        return "income"
    if lowered in {"支出", "支", "出账", "转出", "expense", "out"}:
        return "expense"
    if lowered in {"不计收支", "中性交易", "/", "其他", "neutral"}:
        return None
    if text:
        return None

    # 收支列为空时，尝试用金额正负号判别方向。
    amount_text = _clean_text(raw_amount).replace("¥", "").replace("￥", "").replace(" ", "")
    if amount_text.startswith("+"):
        return "income"
    if amount_text.startswith("-"):
        return "expense"
    return None


def _is_refunded(status_text: str) -> bool:
    return any(marker in status_text for marker in _REFUND_STATUS_MARKERS)


def _parse_amount_cents(raw_amount: object, *, is_cents: bool = False) -> int:
    """去除货币符、千分位、空白与正负号后用 Decimal 精确转分。"""
    text = _clean_text(raw_amount)
    text = text.replace("¥", "").replace("￥", "").replace(",", "").replace("，", "")
    text = re.sub(r"\s+", "", text)
    if not text:
        raise ValueError("金额为空")
    if text[0] in "+-":
        text = text[1:]
    if not text:
        raise ValueError("金额为空")
    try:
        value = Decimal(text)
    except InvalidOperation as exc:
        raise ValueError("金额格式非法") from exc
    if not value.is_finite():
        raise ValueError("金额格式非法")
    scaled = value if is_cents else value * 100
    cents = int(scaled.to_integral_value(rounding=ROUND_HALF_UP))
    if cents <= 0:
        raise ValueError("金额必须大于 0")
    return cents


def _parse_datetime(raw_time: object) -> datetime:
    """解析常见时间格式，统一返回 UTC aware datetime。"""
    text = _clean_text(raw_time)
    if not text:
        raise ValueError("交易时间为空")
    candidate = text[:-1] + "+00:00" if text.endswith("Z") else text
    try:
        parsed = datetime.fromisoformat(candidate)
    except ValueError:
        parsed = None
        for fmt in _DATETIME_FORMATS:
            try:
                parsed = datetime.strptime(candidate, fmt)
                break
            except ValueError:
                continue
        if parsed is None:
            raise ValueError("无法解析交易时间")
    if parsed.tzinfo is None:
        return parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def _parse_currency_code(raw_currency: object) -> str | None:
    text = _clean_text(raw_currency).upper()
    if text and _ISO_CURRENCY_RE.match(text):
        return text
    return None


def _build_dedup_hash(
    external_id: str,
    occurred_at: datetime,
    direction: BillDirection,
    amount_cents: int,
    merchant: str,
    item_desc: str,
    currency: str | None = None,
) -> str:
    if external_id:
        return hashlib.sha256(f"id:{external_id}".encode("utf-8")).hexdigest()
    suffix = f"|{currency}" if currency else ""
    raw = f"{occurred_at.isoformat()}|{direction}|{amount_cents}|{merchant}|{item_desc}{suffix}"
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def _resolve_columns(headers: list[object]) -> dict[str, int | None]:
    return {
        "time": _find_column(headers, _TIME_COLUMNS),
        "amount": _find_column(headers, _AMOUNT_COLUMNS),
        "direction": _find_column(headers, _DIRECTION_COLUMNS),
        "status": _find_column(headers, _STATUS_COLUMNS),
        "merchant": _find_column(headers, _MERCHANT_COLUMNS),
        "item": _find_column(headers, _ITEM_COLUMNS),
        "note": _find_column(headers, _NOTE_COLUMNS),
        "external_id": _find_column(headers, _EXTERNAL_ID_COLUMNS),
        "hint": _find_column(headers, _HINT_COLUMNS),
        "currency": _find_column(headers, _CURRENCY_COLUMNS),
    }


def _parse_rows(rows: Iterable[list[object]]) -> BillParseResult:
    row_iter = iter(rows)
    header_row: list[object] | None = None
    pre_header_rows: list[list[object]] = []

    for row in row_iter:
        normalized = [_normalize_header(cell) for cell in row]
        has_time = any(_is_time_header(cell) for cell in normalized)
        has_amount = any(_is_amount_header(cell) for cell in normalized)
        if has_time and has_amount:
            header_row = row
            break
        pre_header_rows.append(row)

    if header_row is None:
        raise ValueError("未找到有效账单表头：需要同时包含时间列与金额列")

    header_lines = _extract_header_lines(pre_header_rows)
    detected_source = _detect_source(header_lines, header_row)
    columns = _resolve_columns(header_row)

    if columns["time"] is None or columns["amount"] is None:
        raise ValueError("账单表头缺少时间列或金额列")
    amount_is_cents = _normalize_header(header_row[columns["amount"]]) == "amount_cents"

    records: list[ParsedBillRow] = []
    skipped_reasons: dict[str, int] = {}

    def skip(reason: str) -> None:
        skipped_reasons[reason] = skipped_reasons.get(reason, 0) + 1

    for row in row_iter:
        if not any(_clean_text(cell) for cell in row):
            continue

        time_raw = _cell(row, columns["time"])
        raw_amount = _cell(row, columns["amount"])
        # 表尾说明/分页等既无时间也无金额的行直接忽略，不计入跳过原因。
        if not _clean_text(time_raw) and not _clean_text(raw_amount):
            continue

        status_text = _clean_text(_cell(row, columns["status"]))
        if _is_refunded(status_text):
            skip("refunded_or_closed")
            continue

        direction = _resolve_direction(_cell(row, columns["direction"]), raw_amount)
        if direction is None:
            skip("neutral_or_non_cashflow")
            continue

        try:
            occurred_at = _parse_datetime(time_raw)
        except ValueError:
            skip("invalid_datetime")
            continue

        try:
            amount_cents = _parse_amount_cents(raw_amount, is_cents=amount_is_cents)
        except ValueError:
            skip("invalid_amount")
            continue

        merchant = _clean_text(_cell(row, columns["merchant"]))
        item_desc = _clean_text(_cell(row, columns["item"]))
        note = _clean_text(_cell(row, columns["note"]))
        external_id = _clean_text(_cell(row, columns["external_id"]))
        raw_category_hint = _clean_text(_cell(row, columns["hint"]))
        currency = _parse_currency_code(_cell(row, columns["currency"]))

        records.append(
            ParsedBillRow(
                occurred_at=occurred_at,
                direction=direction,
                amount_cents=amount_cents,
                merchant=merchant,
                item_desc=item_desc,
                note=note,
                external_id=external_id,
                dedup_hash=_build_dedup_hash(
                    external_id,
                    occurred_at,
                    direction,
                    amount_cents,
                    merchant,
                    item_desc,
                    currency=currency,
                ),
                raw_category_hint=raw_category_hint,
                currency=currency,
            )
        )

    skipped_count = sum(skipped_reasons.values())
    return BillParseResult(
        detected_source=detected_source,
        header_lines=header_lines,
        records=records,
        skipped_count=skipped_count,
        skipped_reasons={
            reason: count for reason, count in skipped_reasons.items() if count
        },
    )


def parse_bill_path(filename: str, file_path: Path) -> BillParseResult:
    """从磁盘受控临时路径流式解析账单文件；扩展名不支持、内容损坏或无有效表头时抛出 ValueError。"""
    suffix = Path(filename or "").suffix.lower()
    if suffix not in _SUPPORTED_EXTENSIONS:
        raise ValueError("仅支持 .csv 或 .xlsx 格式的账单文件")
    if not file_path.exists() or file_path.stat().st_size <= 0:
        raise ValueError("账单文件内容为空")

    if suffix == ".xlsx":
        return _parse_xlsx_source(file_path)
    return _parse_csv_from_path(file_path)


def parse_bill_file(filename: str, content: bytes) -> BillParseResult:
    """解析账单文件字节；扩展名不支持、内容损坏或无有效表头时抛出 ValueError。"""
    suffix = Path(filename or "").suffix.lower()
    if suffix not in _SUPPORTED_EXTENSIONS:
        raise ValueError("仅支持 .csv 或 .xlsx 格式的账单文件")
    if not content:
        raise ValueError("账单文件内容为空")

    if suffix == ".xlsx":
        return _parse_xlsx_source(io.BytesIO(content))
    return _parse_rows(_iter_csv_rows(content))
