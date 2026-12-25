"""账单导出文件强脱敏引擎：剥离头部实名、正则掩码 PII、精确汇总与关键抽样。"""

from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any

import numpy as np
import pandas as pd

from app.schemas.ai import DesensitizedBillRowOut, RedactionStatsOut
from app.services.bill_parser import BillParseResult, parse_bill_file, parse_bill_path
from app.services.categorizer import HybridCategorizer

_ID_CARD_RE = re.compile(r"(?<!\d)[1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)")
_LONG_NUMBER_RE = re.compile(r"(?<!\d)\d{12,}(?!\d)")
_PHONE_RE = re.compile(r"(?<!\d)1[3-9]\d{9}(?!\d)")
_EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
_ADDRESS_RE = re.compile(
    r"(?:[东西南北中]区)?[A-Za-z0-9一二三四五六七八九十]+(?:栋|号楼|幢|座|宿舍楼)\s*\d{2,4}(?:室|房|寝)?"
)
_HEADER_NAME_RE = re.compile(
    r"(?:微信昵称|昵称|姓名|真实姓名|账号)\s*[:：]\s*\[?([^\]\s,;，；]+)\]?"
)
_TRANSFER_RE = re.compile(
    r"((?:微信|支付宝)?(?:转账|红包|群收款|收款)[-—－]?\s*(?:给)?\s*)([\u4e00-\u9fffA-Za-z·]{1,20})"
)

_INSTITUTION_KEYWORDS = (
    "公司",
    "银行",
    "超市",
    "商店",
    "便利店",
    "商场",
    "平台",
    "科技",
    "餐饮",
    "集团",
    "学校",
    "食堂",
    "商户",
    "官方",
    "有限",
    "股份",
    "医院",
    "药房",
    "美团",
    "饿了么",
    "微信",
    "支付宝",
    "京东",
    "淘宝",
    "当当",
)

_categorizer = HybridCategorizer()


def _format_yuan(cents: int) -> str:
    """纯整数分格式化，避免浮点金额误差。"""
    sign = "-" if cents < 0 else ""
    value = abs(int(cents))
    return f"{sign}{value // 100}.{value % 100:02d}"


def _is_institution(name: str) -> bool:
    return any(keyword in name for keyword in _INSTITUTION_KEYWORDS)


def _redact_text(text: str | None, names: list[str]) -> tuple[str, dict[str, int]]:
    """对一个文本字段执行头部实名兜底替换与全部 PII 正则掩码。"""
    result = str(text or "")
    for name in names:
        if name:
            result = result.replace(name, "[已脱敏姓名]")

    counts = {
        "phone": 0,
        "id_card": 0,
        "long_number": 0,
        "email": 0,
        "address": 0,
        "personal_transfer": 0,
    }
    result, counts["id_card"] = _ID_CARD_RE.subn("[已脱敏证件]", result)
    result, counts["long_number"] = _LONG_NUMBER_RE.subn(
        "[已脱敏单号/卡号]", result
    )
    result, counts["phone"] = _PHONE_RE.subn("[已脱敏手机]", result)
    result, counts["email"] = _EMAIL_RE.subn("[已脱敏邮箱]", result)
    result, counts["address"] = _ADDRESS_RE.subn("[已脱敏地址]", result)
    result, counts["personal_transfer"] = _TRANSFER_RE.subn(
        r"\1[个人转账对象]", result
    )
    return result, counts


@dataclass(slots=True)
class _InternalRow:
    occurred_at: datetime
    row: DesensitizedBillRowOut


@dataclass(slots=True)
class DesensitizedBillBundle:
    """脱敏后的账单文件全量汇总与抽样包。"""

    detected_source: str
    date_range: str
    total_rows: int
    skipped_count: int
    summary_stats: dict[str, Any]
    redaction_stats: RedactionStatsOut
    preview_rows: list[DesensitizedBillRowOut]
    sample_rows: list[DesensitizedBillRowOut]


def _empty_frame() -> pd.DataFrame:
    return pd.DataFrame(
        {
            "date": pd.Series(dtype="object"),
            "direction": pd.Series(dtype="object"),
            "category": pd.Series(dtype="object"),
            "redacted_desc": pd.Series(dtype="object"),
            "amount_cents": pd.Series(dtype="int64"),
        }
    )


def _summarize(rows: list[_InternalRow]) -> dict[str, Any]:
    if rows:
        frame = pd.DataFrame.from_records(
            [item.row.model_dump() for item in rows]
        )
        frame["amount_cents"] = frame["amount_cents"].astype("int64")
    else:
        frame = _empty_frame()

    expenses = frame.loc[frame["direction"] == "expense"]
    incomes = frame.loc[frame["direction"] == "income"]
    total_expense_cents = int(expenses["amount_cents"].sum())
    total_income_cents = int(incomes["amount_cents"].sum())

    category_breakdown: list[dict[str, Any]] = []
    if total_expense_cents > 0:
        grouped = (
            expenses.groupby("category", sort=False)["amount_cents"]
            .agg(["sum", "count"])
            .reset_index()
        )
        grouped = grouped.rename(
            columns={"sum": "amount_cents", "count": "tx_count"}
        )
        grouped = grouped.sort_values(
            "amount_cents", ascending=False, kind="stable"
        )
        for item in grouped.itertuples(index=False):
            amount = int(item.amount_cents)
            category_breakdown.append(
                {
                    "category": str(item.category),
                    "amount_cents": amount,
                    "count": int(item.tx_count),
                    "ratio": round(amount / total_expense_cents, 4),
                }
            )

    takeout = expenses[expenses["category"] == "外卖聚餐"]
    drink_snack = expenses[expenses["category"] == "奶茶零食"]
    takeout_cents = int(takeout["amount_cents"].sum())
    drink_snack_cents = int(drink_snack["amount_cents"].sum())
    combined_cents = takeout_cents + drink_snack_cents
    latte_factor = {
        "takeout_count": int(len(takeout)),
        "takeout_cents": takeout_cents,
        "drink_snack_count": int(len(drink_snack)),
        "drink_snack_cents": drink_snack_cents,
        "combined_cents": combined_cents,
        "combined_ratio": (
            round(combined_cents / total_expense_cents, 4)
            if total_expense_cents > 0
            else 0.0
        ),
    }

    anomalies: list[dict[str, Any]] = []
    if len(expenses) >= 5:
        amounts = expenses["amount_cents"].to_numpy(dtype=float)
        first_quartile = float(np.percentile(amounts, 25))
        third_quartile = float(np.percentile(amounts, 75))
        iqr = third_quartile - first_quartile
        threshold = max(
            10_000, int(round(third_quartile + 1.5 * iqr))
        )
        flagged = expenses[
            expenses["amount_cents"] > threshold
        ].sort_values("amount_cents", ascending=False, kind="stable")
        for item in flagged.itertuples(index=False):
            amount = int(item.amount_cents)
            anomalies.append(
                {
                    "date": str(item.date),
                    "category": str(item.category),
                    "amount_cents": amount,
                    "amount_yuan": _format_yuan(amount),
                    "reason": (
                        "单笔高于常规消费上限（IQR 阈值 "
                        f"¥{_format_yuan(threshold)}）"
                    ),
                    "redacted_desc": str(item.redacted_desc),
                }
            )

    return {
        "total_rows": len(rows),
        "total_expense_cents": total_expense_cents,
        "total_income_cents": total_income_cents,
        "net_balance_cents": total_income_cents - total_expense_cents,
        "category_breakdown": category_breakdown,
        "latte_factor": latte_factor,
        "anomalies": anomalies,
    }


def _select_samples(
    rows: list[_InternalRow], limit: int
) -> list[_InternalRow]:
    """优先大额记录，再按时间均匀抽样，最后补齐到上限。"""
    if limit <= 0 or not rows:
        return []
    if len(rows) <= limit:
        return list(rows)

    indices: set[int] = set()
    large_slots = min(len(rows), max(1, limit // 4))
    ranked = sorted(
        range(len(rows)),
        key=lambda index: (-rows[index].row.amount_cents, index),
    )
    indices.update(ranked[:large_slots])

    remaining = limit - len(indices)
    if remaining > 0:
        total = len(rows)
        for slot in range(remaining):
            indices.add(min(total - 1, (slot * total) // remaining))

    index = 0
    while len(indices) < limit and index < len(rows):
        indices.add(index)
        index += 1

    return [rows[index] for index in sorted(indices)[:limit]]


def _desensitize_parsed(
    parsed: BillParseResult,
    max_sample_rows: int = 80,
    user_rules: dict[str, str] | None = None,
) -> DesensitizedBillBundle:
    """将已解析的账单结果转换为强脱敏汇总、预览与 LLM 抽样。"""

    header_names: list[str] = []
    for line in parsed.header_lines:
        for match in _HEADER_NAME_RE.finditer(line):
            name = match.group(1).strip()
            if name and name not in header_names:
                header_names.append(name)

    redaction_totals = {
        "phone": 0,
        "id_card": 0,
        "long_number": 0,
        "email": 0,
        "address": 0,
        "personal_transfer": 0,
    }
    rows: list[_InternalRow] = []

    for record in parsed.records:
        merchant, merchant_counts = _redact_text(
            record.merchant, header_names
        )
        item_desc, item_counts = _redact_text(
            record.item_desc, header_names
        )
        note, note_counts = _redact_text(record.note, header_names)

        transfer_context = f"{record.raw_category_hint} {record.item_desc}"
        if (
            merchant
            and "[个人转账对象]" not in merchant
            and any(
                keyword in transfer_context
                for keyword in ("转账", "红包", "群收款", "收款", "AA收款", "亲属卡")
            )
            and not _is_institution(merchant)
        ):
            merchant = "[个人转账对象]"
            merchant_counts["personal_transfer"] += 1

        for key in redaction_totals:
            redaction_totals[key] += (
                merchant_counts[key] + item_counts[key] + note_counts[key]
            )

        category = _categorizer.predict(
            record.merchant,
            record.item_desc,
            record.direction,
            user_rules=user_rules or None,
        )
        description = " | ".join(
            part for part in (merchant, item_desc, note) if part
        )
        description = re.sub(r"\s+", " ", description).strip()

        rows.append(
            _InternalRow(
                occurred_at=record.occurred_at,
                row=DesensitizedBillRowOut(
                    date=record.occurred_at.date().isoformat(),
                    direction=record.direction,
                    category=category,
                    redacted_desc=description,
                    amount_cents=record.amount_cents,
                ),
            )
        )

    rows.sort(key=lambda item: (item.occurred_at, item.row.date))
    summary_stats = _summarize(rows)

    header_stripped = bool(parsed.header_lines)
    redaction_stats = RedactionStatsOut(
        header_stripped=header_stripped,
        header_lines_removed=len(parsed.header_lines),
        phone_count=redaction_totals["phone"],
        id_card_count=redaction_totals["id_card"],
        long_number_count=redaction_totals["long_number"],
        email_count=redaction_totals["email"],
        address_count=redaction_totals["address"],
        personal_transfer_count=redaction_totals["personal_transfer"],
        total_redacted=(
            sum(redaction_totals.values())
            + (1 if header_stripped else 0)
        ),
    )

    date_range = (
        f"{rows[0].row.date} ~ {rows[-1].row.date}" if rows else "空"
    )

    return DesensitizedBillBundle(
        detected_source=parsed.detected_source,
        date_range=date_range,
        total_rows=len(rows),
        skipped_count=parsed.skipped_count,
        summary_stats=summary_stats,
        redaction_stats=redaction_stats,
        preview_rows=[item.row for item in rows[:15]],
        sample_rows=[
            item.row
            for item in _select_samples(rows, max_sample_rows)
        ],
    )


def desensitize_bill_path(
    filename: str,
    file_path: Path,
    max_sample_rows: int = 80,
    user_rules: dict[str, str] | None = None,
) -> DesensitizedBillBundle:
    """从临时文件路径流式解析账单并生成强脱敏汇总、预览与 LLM 抽样。"""
    parsed = parse_bill_path(filename, file_path)
    return _desensitize_parsed(
        parsed,
        max_sample_rows=max_sample_rows,
        user_rules=user_rules,
    )


def desensitize_bill_file(
    filename: str,
    content: bytes,
    max_sample_rows: int = 80,
    user_rules: dict[str, str] | None = None,
) -> DesensitizedBillBundle:
    """解析账单文件字节并生成强脱敏汇总、预览与 LLM 抽样。"""
    parsed = parse_bill_file(filename, content)
    return _desensitize_parsed(
        parsed,
        max_sample_rows=max_sample_rows,
        user_rules=user_rules,
    )
