"""一句话 AI 速记服务：AI 兼容接口优先，失败回退本地中文规则解析。"""

from __future__ import annotations

import json
import re
from datetime import date, datetime, timedelta, timezone
from typing import Any

from app.schemas.ai import QuickBillDraftOut, QuickParseResponse
from app.schemas.bills import normalize_tags
from app.services.ai_service import (
    _sanitize_secret,
    chat_completion,
    validate_ai_base_url,
)
from app.services.categorizer import HybridCategorizer

_categorizer = HybridCategorizer()

_SPLIT_RE = re.compile(r"[，,；;\n]+|顺手|又|还")
_DATE_WORD_RE = re.compile(r"(前天|昨天|昨日|今天|今日)")
_EXPLICIT_DATE_RE = re.compile(
    r"(?:(\d{4})\s*[-/年]\s*)?(\d{1,2})\s*[-/月]\s*(\d{1,2})\s*日?"
)
_HASHTAG_RE = re.compile(r"#([^\s#，,；;]+)")
_IN_BIZ_RE = re.compile(
    r"在\s*([^\s，,；;]{1,16}?)(?=吃|买|喝|花|用|点|充|交|剪|打|$|\s)"
)
_KNOWN_MERCHANTS = (
    "瑞幸咖啡",
    "瑞幸",
    "蜜雪冰城",
    "蜜雪",
    "茶百道",
    "霸王茶姬",
    "喜茶",
    "美团外卖",
    "美团",
    "饿了么",
    "一食堂",
    "二食堂",
    "三食堂",
    "教工餐厅",
    "学校食堂",
    "食堂",
    "图书馆",
    "打印店",
    "文具店",
    "校园超市",
    "超市",
    "屈臣氏",
    "沃尔玛",
    "名创优品",
    "滴滴",
    "哈啰",
    "高铁",
    "12306",
    "地铁",
    "公交",
    "KTV",
    "电影院",
    "体育馆",
    "药店",
    "医院",
)
_INCOME_KEYWORDS = (
    "生活费",
    "兼职",
    "奖学金",
    "助学金",
    "红包",
    "报销",
    "工资",
    "家教",
    "稿费",
    "实习",
    "零花钱",
)
_AMOUNT_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"[¥￥]\s*(\d+(?:\.\d+)?)"), "yuan"),
    (re.compile(r"(\d+)\s*块\s*(\d)\s*毛?"), "yuan_jiao"),
    (
        re.compile(
            r"(\d+(?:\.\d+)?)\s*(?:块钱|块|元|RMB|rmb)"
        ),
        "yuan",
    ),
)
_FALLBACK_NUMBER_RE = re.compile(r"(?<![\d.])(\d+(?:\.\d+)?)(?![\d.])")
_NON_MONEY_UNITS = set("杯个份次人瓶包件张本支盒碗只天岁点号日期月年")


def _to_cents(value: str) -> int:
    return int(round(float(value) * 100))


def _extract_amount(segment: str) -> tuple[int | None, str]:
    """从片段中提取金额（整数分）并返回去掉金额片段后的文本。"""
    for pattern, kind in _AMOUNT_PATTERNS:
        match = pattern.search(segment)
        if not match:
            continue
        if kind == "yuan_jiao":
            cents = int(match.group(1)) * 100 + int(match.group(2)) * 10
        else:
            cents = _to_cents(match.group(1))
        remaining = (segment[: match.start()] + " " + segment[match.end() :]).strip()
        return cents, remaining

    for match in reversed(list(_FALLBACK_NUMBER_RE.finditer(segment))):
        start, end = match.span()
        prev_char = segment[start - 1] if start > 0 else ""
        next_text = segment[end : end + 2]
        if prev_char in set(":：/-"):
            continue
        if next_text[:1] in set(":-/"):
            continue
        if next_text[:1] in _NON_MONEY_UNITS:
            continue
        cents = _to_cents(match.group(1))
        remaining = (segment[:start] + " " + segment[end:]).strip()
        return cents, remaining
    return None, segment


def _extract_date(segment: str, reference: date) -> tuple[date, str]:
    """识别今天/昨天/前天与显式日期，返回 (日期, 去掉日期后的文本)。"""
    match = _DATE_WORD_RE.search(segment)
    if match:
        offset = {
            "今天": 0,
            "今日": 0,
            "昨天": 1,
            "昨日": 1,
            "前天": 2,
        }[match.group(1)]
        remaining = (segment[: match.start()] + " " + segment[match.end() :]).strip()
        return reference - timedelta(days=offset), remaining

    explicit = _EXPLICIT_DATE_RE.search(segment)
    if explicit:
        year_raw, month_raw, day_raw = explicit.groups()
        year_value = int(year_raw) if year_raw else reference.year
        try:
            parsed = date(year_value, int(month_raw), int(day_raw))
        except ValueError:
            parsed = reference
        else:
            remaining = (
                segment[: explicit.start()] + " " + segment[explicit.end() :]
            ).strip()
            return parsed, remaining
    return reference, segment


def _clean_text(value: str) -> str:
    cleaned = re.sub(r"\s+", " ", value).strip(" ，,。.;；:：-")
    cleaned = re.sub(r"^(?:花(?:了)?|买(?:了)?|吃(?:了)?|喝(?:了)?|用(?:了)?|充(?:了)?|交(?:了)?)", "", cleaned)
    return cleaned.strip(" ，,。.;；:：")


def _parse_local_segment(
    segment: str, reference: date
) -> QuickBillDraftOut | None:
    raw_segment = segment.strip()
    if not raw_segment:
        return None

    occurred, working = _extract_date(raw_segment, reference)
    tags = normalize_tags([match.group(1) for match in _HASHTAG_RE.finditer(working)])
    working = _HASHTAG_RE.sub(" ", working).strip()

    amount_cents, working = _extract_amount(working)
    if amount_cents is None or amount_cents <= 0:
        return None

    lowered = f"{raw_segment} {working}".lower()
    direction = (
        "income"
        if any(keyword in lowered for keyword in _INCOME_KEYWORDS)
        else "expense"
    )

    merchant = ""
    in_biz = _IN_BIZ_RE.search(working)
    if in_biz:
        merchant = in_biz.group(1).strip()
        working = (working[: in_biz.start()] + " " + working[in_biz.end() :]).strip()
    else:
        for candidate in _KNOWN_MERCHANTS:
            if candidate in working:
                merchant = candidate
                working = working.replace(candidate, " ", 1)
                break

    item_desc = _clean_text(working)
    if not item_desc:
        item_desc = _clean_text(
            _HASHTAG_RE.sub(" ", _DATE_WORD_RE.sub(" ", raw_segment))
        ) or "速记"
    if not merchant:
        merchant = ""

    category = _categorizer.predict(merchant, item_desc, direction)
    return QuickBillDraftOut(
        direction=direction,  # type: ignore[arg-type]
        amount_cents=amount_cents,
        category=category,
        merchant=merchant,
        item_desc=item_desc[:256],
        occurred_date=occurred.isoformat(),
        note=raw_segment[:512],
        tags=tags,
    )


def parse_quick_text_locally(
    text: str, reference_date: date | None = None
) -> list[QuickBillDraftOut]:
    """本地中文自然语言规则解析器，支持多笔拆分与常见金额写法。"""
    reference = reference_date or datetime.now(timezone.utc).date()
    segments = _SPLIT_RE.split(text)
    items: list[QuickBillDraftOut] = []
    for segment in segments:
        parsed = _parse_local_segment(segment, reference)
        if parsed is not None:
            items.append(parsed)
    if not items:
        raise ValueError(
            "未识别到任何金额，请包含如 18.5、18块5、3块、¥25 的金额"
        )
    return items


def _extract_json_array(content: str) -> list[Any]:
    raw = (content or "").strip()
    raw = re.sub(
        r"<think[^>]*>.*?</think\s*>",
        "",
        raw,
        flags=re.IGNORECASE | re.DOTALL,
    ).strip()
    if raw.startswith("```"):
        raw = re.sub(r"^```[a-zA-Z0-9_-]*\s*", "", raw)
        raw = re.sub(r"\s*```$", "", raw)
    try:
        parsed = json.loads(raw)
    except (TypeError, ValueError):
        start = raw.find("[")
        end = raw.rfind("]")
        if start < 0 or end <= start:
            raise ValueError("AI 返回内容不是合法 JSON 数组") from None
        try:
            parsed = json.loads(raw[start : end + 1])
        except (TypeError, ValueError) as exc:
            raise ValueError("AI 返回内容不是合法 JSON 数组") from exc
    if isinstance(parsed, dict):
        for key in ("items", "bills", "data"):
            if isinstance(parsed.get(key), list):
                parsed = parsed[key]
                break
    if not isinstance(parsed, list):
        raise ValueError("AI 返回内容不是 JSON 数组")
    return parsed


def _normalize_ai_items(
    raw_items: list[Any], reference: date
) -> list[QuickBillDraftOut]:
    items: list[QuickBillDraftOut] = []
    for raw in raw_items:
        if not isinstance(raw, dict):
            continue
        direction_raw = str(raw.get("direction") or "expense").strip().lower()
        direction = "income" if direction_raw in {"income", "收入"} else "expense"
        amount_raw = raw.get("amount_cents")
        if amount_raw is None and raw.get("amount") is not None:
            try:
                amount_raw = int(round(float(raw["amount"]) * 100))
            except (TypeError, ValueError):
                amount_raw = None
        try:
            amount_cents = int(amount_raw)
        except (TypeError, ValueError):
            continue
        if amount_cents <= 0:
            continue
        occurred_raw = str(raw.get("occurred_date") or "").strip()
        try:
            occurred = date.fromisoformat(occurred_raw) if occurred_raw else reference
        except ValueError:
            occurred = reference
        merchant = str(raw.get("merchant") or "").strip()[:128]
        item_desc = str(raw.get("item_desc") or "").strip()[:256] or "速记"
        category = str(raw.get("category") or "").strip()[:64]
        if not category:
            category = _categorizer.predict(merchant, item_desc, direction)
        tags_value = raw.get("tags")
        tags = normalize_tags(tags_value if isinstance(tags_value, list) else [])
        items.append(
            QuickBillDraftOut(
                direction=direction,  # type: ignore[arg-type]
                amount_cents=amount_cents,
                category=category,
                merchant=merchant,
                item_desc=item_desc,
                occurred_date=occurred.isoformat(),
                note=str(raw.get("note") or "")[:512],
                tags=tags,
            )
        )
    if not items:
        raise ValueError("AI 未返回有效账单草稿")
    return items


def _build_ai_messages(text: str, reference: date) -> list[dict[str, str]]:
    system = (
        "你是「轻账校园」的一句话账单速记解析器。"
        "请从用户文本中解析出一笔或多笔收支，只输出严格 JSON 数组，不要 Markdown 代码块或解释。"
        "数组元素字段固定为：direction（expense 或 income）、amount_cents（整数分）、"
        "category（中文分类）、merchant（商户/来源）、item_desc（商品说明）、"
        "occurred_date（YYYY-MM-DD）、note（备注）、tags（字符串数组）。"
        "金额必须换算为整数分，例如 18.5 元=1850、3 块=300。"
    )
    user = (
        f"参考日期：{reference.isoformat()}\n"
        f"速记内容：{text}"
    )
    return [
        {"role": "system", "content": system},
        {"role": "user", "content": user},
    ]


async def parse_quick_bills(
    text: str,
    reference_date: date | None = None,
    *,
    base_url: str | None = None,
    api_key: str | None = None,
    model_name: str | None = None,
    allow_private: bool = False,
) -> QuickParseResponse:
    """优先走 AI 解析并严格校验 JSON；无凭据或调用失败时回退本地规则解析。"""
    reference = reference_date or datetime.now(timezone.utc).date()
    base = (base_url or "").strip()
    key = (api_key or "").strip()
    model = (model_name or "").strip()

    if not base or not key or not model:
        items = parse_quick_text_locally(text, reference)
        return QuickParseResponse(
            items=items,
            engine_used="local_rule",
            fallback_reason=None,
        )

    chat_url = validate_ai_base_url(base, allow_private)

    fallback_reason: str | None = None
    try:
        content, _ = await chat_completion(
            chat_url,
            key,
            model,
            _build_ai_messages(text, reference),
            max_tokens=1024,
            temperature=0.2,
            enable_thinking=False,
            retry_on_empty=False,
        )
        raw_items = _extract_json_array(content)
        items = _normalize_ai_items(raw_items, reference)
        items = [
            item.model_copy(
                update={
                    "category": _sanitize_secret(item.category, key),
                    "merchant": _sanitize_secret(item.merchant, key),
                    "item_desc": _sanitize_secret(item.item_desc, key),
                    "note": _sanitize_secret(item.note, key),
                    "tags": [
                        _sanitize_secret(tag, key) for tag in item.tags
                    ],
                }
            )
            for item in items
        ]
        return QuickParseResponse(
            items=items,
            engine_used="ai",
            fallback_reason=None,
        )
    except RuntimeError as exc:
        fallback_reason = _sanitize_secret(
            f"AI 速记失败（{exc}），已回退本地规则解析", key
        )
    except ValueError as exc:
        fallback_reason = _sanitize_secret(
            f"AI 速记返回格式无法解析（{exc}），已回退本地规则解析", key
        )

    items = parse_quick_text_locally(text, reference)
    return QuickParseResponse(
        items=items,
        engine_used="local_rule",
        fallback_reason=_sanitize_secret(fallback_reason or "", key) or None,
    )
