"""纯 Python 双模式 OCR 版面解析：纸质热敏小票与外卖截图。"""

from __future__ import annotations

import re
from dataclasses import dataclass
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from statistics import median
from typing import Literal

from app.schemas.splits import OcrFeeOut, OcrItemOut, OcrResponse


@dataclass(slots=True)
class OcrTextBox:
    """OCR 引擎输出的一个文本框。"""

    text: str
    box: list[list[float]]
    score: float


@dataclass(slots=True)
class _TextRow:
    """按纵向位置聚类后的一行文本。"""

    boxes: list[OcrTextBox]
    y: float
    text: str
    score: float


_TRAILING_PRICE_RE = re.compile(
    r"(?:¥|￥)?\s*(\d+(?:,\d{3})*(?:\.\d{1,2})?)\s*$"
)
_NUMBER_RE = re.compile(r"-?\d+(?:,\d{3})*(?:\.\d{1,2})?")

_RECEIPT_TOTAL_KEYWORDS = ("合计", "总计", "实付", "应付", "应收", "小计")
_RECEIPT_NOISE_KEYWORDS = (
    "地址",
    "电话",
    "tel",
    "税号",
    "收银员",
    "找零",
    "找赎",
    "支付方式",
    "微信支付",
    "支付宝",
    "单号",
    "流水号",
    "交易时间",
    "打印时间",
    "欢迎光临",
    "谢谢惠顾",
    "会员积分",
    "实收",
    "现金",
)

_TAKEOUT_FEATURES = (
    "美团",
    "饿了么",
    "配送费",
    "打包费",
    "餐盒费",
    "包装费",
    "神券",
    "红包",
    "满减",
    "店铺优惠",
    "实付",
    "订单详情",
    "骑手",
    "再来一单",
)
_TAKEOUT_STRONG_FEATURES = (
    "美团",
    "饿了么",
    "配送费",
    "打包费",
    "包装费",
    "餐盒费",
    "神券",
    "满减",
)

_TAKEOUT_NOISE_KEYWORDS = (
    "订单详情",
    "已完成",
    "已送达",
    "再来一单",
    "申请售后",
    "联系商家",
    "拨打电话",
    "订单号",
    "下单时间",
    "配送信息",
    "收货地址",
    "支付方式",
    "在线支付",
    "美团外卖",
    "饿了么",
    "商品小计",
    "小计",
    "已优惠",
    "共优惠",
)

_TAKEOUT_FEE_KEYWORDS = ("配送费", "打包费", "餐盒费", "包装费", "加急费")
_TAKEOUT_DISCOUNT_KEYWORDS = (
    "满减",
    "神券",
    "红包",
    "店铺优惠",
    "平台优惠",
    "减免",
    "津贴",
    "立减",
)
_TAKEOUT_DISCOUNT_PATTERN = re.compile(r"满\s*\d+\s*减\s*\d+")
_TAKEOUT_TOTAL_KEYWORDS = ("实付", "实际支付", "实付款", "合计", "总计")


def _bounds(box: OcrTextBox) -> tuple[float, float, float, float]:
    xs = [float(point[0]) for point in box.box]
    ys = [float(point[1]) for point in box.box]
    return min(xs), min(ys), max(xs), max(ys)


def _center(box: OcrTextBox) -> tuple[float, float]:
    x1, y1, x2, y2 = _bounds(box)
    return (x1 + x2) / 2.0, (y1 + y2) / 2.0


def _height(box: OcrTextBox) -> float:
    _, y1, _, y2 = _bounds(box)
    return max(0.0, y2 - y1)


def _median_height(boxes: list[OcrTextBox]) -> float:
    heights = [_height(box) for box in boxes if _height(box) > 0]
    return float(median(heights)) if heights else 20.0


def _clean_text(text: str) -> str:
    return re.sub(r"\s+", " ", str(text).replace("\u00a0", " ")).strip()


def _clamp_confidence(value: float) -> float:
    return round(min(1.0, max(0.0, float(value))), 4)


def _parse_amount_text(raw: str) -> int | None:
    """用 Decimal 精确把金额文本转成整数分。"""
    text = raw.replace("¥", "").replace("￥", "").replace(",", "").replace("，", "")
    text = re.sub(r"\s+", "", text).strip()
    if not text:
        return None
    if text[0] in "+-":
        text = text[1:]
    if not re.fullmatch(r"\d+(?:\.\d{1,2})?", text):
        return None
    try:
        value = Decimal(text)
    except InvalidOperation:
        return None
    if not value.is_finite():
        return None
    cents = int((value * 100).to_integral_value(rounding=ROUND_HALF_UP))
    return cents if cents > 0 else None


def _parse_price_text(text: str) -> int | None:
    """只接受纯价格文本（可带货币符/千分位），用于定位右侧价格锚点。"""
    cleaned = text.replace("¥", "").replace("￥", "").replace(",", "").replace(" ", "").strip()
    if not re.fullmatch(r"\d+(?:\.\d{1,2})?", cleaned):
        return None
    return _parse_amount_text(cleaned)


def _extract_last_amount(text: str) -> int | None:
    matches = list(_NUMBER_RE.finditer(text))
    for match in reversed(matches):
        cents = _parse_amount_text(match.group(0))
        if cents is not None:
            return cents
    return None


def _cluster_rows(boxes: list[OcrTextBox], tolerance: float) -> list[_TextRow]:
    """按文本框中心 Y 坐标聚类逻辑行，并在行内按 X 从左到右拼接。"""
    ordered = sorted(boxes, key=lambda box: (_center(box)[1], _bounds(box)[0]))
    groups: list[list[OcrTextBox]] = []
    for box in ordered:
        center_y = _center(box)[1]
        if groups:
            current = groups[-1]
            current_y = sum(_center(item)[1] for item in current) / len(current)
            if abs(center_y - current_y) <= tolerance:
                current.append(box)
                continue
        groups.append([box])

    rows: list[_TextRow] = []
    for group in groups:
        group.sort(key=lambda box: _bounds(box)[0])
        text = _clean_text(" ".join(_clean_text(box.text) for box in group))
        score = sum(box.score for box in group) / len(group)
        rows.append(
            _TextRow(
                boxes=group,
                y=sum(_center(box)[1] for box in group) / len(group),
                text=text,
                score=score,
            )
        )
    return rows


def _detect_takeout_mode(boxes: list[OcrTextBox]) -> bool:
    joined = " ".join(box.text for box in boxes)
    hits = {keyword for keyword in _TAKEOUT_FEATURES if keyword in joined}
    if any(keyword in hits for keyword in _TAKEOUT_STRONG_FEATURES):
        return True
    return len(hits) >= 2


def _is_noise_name(name: str) -> bool:
    if not name:
        return True
    if not re.search(r"[0-9A-Za-z\u4e00-\u9fff]", name):
        return True
    if re.fullmatch(r"[\d\s.,%]+", name):
        return True
    return False


def _clean_item_name(name: str) -> str:
    cleaned = _clean_text(name).strip(" \t¥￥-—·•*×xX")
    cleaned = re.sub(r"\s+", " ", cleaned)
    cleaned = re.sub(
        r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", cleaned
    )
    return cleaned.strip()


def _split_quantity(text: str) -> tuple[str, int]:
    """从商品行左侧文本中提取数量标记并剥离。"""
    text = text.strip()
    patterns = (
        r"(?:[xX×*])\s*(\d+)\s*$",
        r"(\d+)\s*(?:份|个|瓶|杯|件|盒)\s*$",
        r"(?:^|\s)(\d{1,2})\s*$",
    )
    for pattern in patterns:
        match = re.search(pattern, text)
        if not match:
            continue
        quantity = int(match.group(1))
        if quantity <= 0:
            continue
        name = (text[: match.start()] + " " + text[match.end() :]).strip()
        return name, quantity
    return text, 1


def _find_receipt_total(rows: list[_TextRow]) -> int | None:
    best_rank: int | None = None
    best_cents: int | None = None
    for row in rows:
        rank: int | None = None
        for index, keyword in enumerate(_RECEIPT_TOTAL_KEYWORDS):
            if keyword in row.text:
                rank = index
                break
        if rank is None:
            continue
        match = _TRAILING_PRICE_RE.search(row.text)
        cents = _parse_amount_text(match.group(1)) if match else None
        if cents is None:
            cents = _extract_last_amount(row.text)
        if cents is None:
            continue
        if best_rank is None or rank <= best_rank:
            best_rank = rank
            best_cents = cents
    return best_cents


def _is_receipt_noise(text: str) -> bool:
    lowered = text.lower()
    return any(keyword in lowered for keyword in _RECEIPT_NOISE_KEYWORDS)


def _parse_receipt(
    boxes: list[OcrTextBox], img_w: int, img_h: int, rows: list[_TextRow]
) -> OcrResponse:
    del boxes, img_w, img_h
    items: list[OcrItemOut] = []
    detected_total = _find_receipt_total(rows)

    for row in rows:
        text = row.text
        if _is_receipt_noise(text):
            continue
        if any(keyword in text for keyword in _RECEIPT_TOTAL_KEYWORDS):
            continue
        match = _TRAILING_PRICE_RE.search(text)
        if not match:
            continue
        cents = _parse_amount_text(match.group(1))
        if cents is None:
            continue
        left = text[: match.start()].strip()
        name, quantity = _split_quantity(left)
        name = _clean_item_name(name)
        if _is_noise_name(name):
            continue
        items.append(
            OcrItemOut(
                name=name,
                quantity=quantity,
                price_cents=cents,
                confidence=_clamp_confidence(row.score),
            )
        )

    extra_fee = 0
    diff_cents = (
        (sum(item.price_cents for item in items) + extra_fee - detected_total)
        if detected_total is not None
        else None
    )

    return OcrResponse(
        detected_mode="receipt",
        items=items,
        detected_fees=[],
        detected_discounts=[],
        detected_extra_fee_cents=extra_fee,
        detected_total_cents=detected_total,
        diff_cents=diff_cents,
        raw_lines=[row.text for row in rows],
    )


def _is_takeout_noise(text: str) -> bool:
    stripped = text.strip()
    if not stripped:
        return True
    if re.fullmatch(r"\d{1,2}:\d{2}", stripped):
        return True
    if re.fullmatch(r"\d{1,3}%", stripped):
        return True
    if re.search(r"共\s*\d+\s*件", stripped):
        return True
    lowered = stripped.lower()
    return any(keyword in lowered for keyword in _TAKEOUT_NOISE_KEYWORDS)


def _first_keyword(text: str, keywords: tuple[str, ...]) -> str | None:
    for keyword in keywords:
        if keyword in text:
            return keyword
    return None


def _discount_name(text: str) -> str | None:
    keyword = _first_keyword(text, _TAKEOUT_DISCOUNT_KEYWORDS)
    if keyword is not None:
        return keyword
    match = _TAKEOUT_DISCOUNT_PATTERN.search(text)
    return match.group(0) if match else None


def _total_rank(text: str) -> int | None:
    for index, keyword in enumerate(_TAKEOUT_TOTAL_KEYWORDS):
        if keyword in text:
            return index
    return None


def _append_unique_fee(
    target: list[OcrFeeOut], name: str, amount_cents: int
) -> None:
    for existing in target:
        if existing.name == name and existing.amount_cents == amount_cents:
            return
    target.append(OcrFeeOut(name=name, amount_cents=amount_cents))


def _parse_takeout_rows(rows: list[_TextRow]):
    fees: list[OcrFeeOut] = []
    discounts: list[OcrFeeOut] = []
    total_candidates: list[tuple[int, int]] = []
    excluded_ids: set[int] = set()

    for row in rows:
        if _is_takeout_noise(row.text):
            excluded_ids.update(id(box) for box in row.boxes)
            continue

        fee_keyword = _first_keyword(row.text, _TAKEOUT_FEE_KEYWORDS)
        if fee_keyword is not None:
            cents = _extract_last_amount(row.text)
            if cents is not None:
                _append_unique_fee(fees, fee_keyword, cents)
            excluded_ids.update(id(box) for box in row.boxes)
            continue

        discount_name = _discount_name(row.text)
        if discount_name is not None:
            cents = _extract_last_amount(row.text)
            if cents is not None:
                _append_unique_fee(discounts, discount_name, cents)
            excluded_ids.update(id(box) for box in row.boxes)
            continue

        total_rank = _total_rank(row.text)
        if total_rank is not None:
            cents = _extract_last_amount(row.text)
            if cents is not None:
                total_candidates.append((total_rank, cents))
            excluded_ids.update(id(box) for box in row.boxes)
            continue

    detected_total: int | None = None
    best_rank: int | None = None
    for rank, cents in total_candidates:
        if best_rank is None or rank <= best_rank:
            best_rank = rank
            detected_total = cents

    return fees, discounts, detected_total, excluded_ids


def _merge_item_text(boxes: list[OcrTextBox]) -> tuple[str, int]:
    quantity = 1
    parts: list[str] = []
    for box in boxes:
        text = box.text.strip()
        if not text:
            continue
        match = re.search(r"[xX×*]\s*(\d+)", text)
        if match:
            quantity = int(match.group(1))
            text = (text[: match.start()] + text[match.end() :]).strip()
        else:
            match = re.search(r"(\d+)\s*(?:份|个|瓶|杯|件|盒)", text)
            if match:
                quantity = int(match.group(1))
                text = (text[: match.start()] + text[match.end() :]).strip()
        if text:
            parts.append(text)
    return "".join(parts).strip(), max(1, quantity)


def _parse_takeout(
    boxes: list[OcrTextBox],
    img_w: int,
    img_h: int,
    rows: list[_TextRow],
    median_height: float,
) -> OcrResponse:
    del img_h
    fees, discounts, detected_total, excluded_ids = _parse_takeout_rows(rows)

    anchors: list[tuple[OcrTextBox, int]] = []
    for box in boxes:
        if id(box) in excluded_ids:
            continue
        text = box.text.strip()
        if not text:
            continue
        cents = _parse_price_text(text)
        if cents is None:
            continue
        center_x, _ = _center(box)
        if center_x < img_w * 0.55:
            continue
        anchors.append((box, cents))

    anchors.sort(key=lambda item: (_center(item[0])[1], _bounds(item[0])[0]))
    anchor_ids = {id(box) for box, _ in anchors}

    candidates = [
        box
        for box in boxes
        if id(box) not in excluded_ids
        and id(box) not in anchor_ids
        and box.text.strip()
    ]

    assignments: dict[int, list[OcrTextBox]] = {
        id(anchor_box): [] for anchor_box, _ in anchors
    }
    row_tolerance = max(12.0, median_height * 0.7)
    max_distance = max(120.0, median_height * 4.5)
    upper_tolerance = max(12.0, median_height * 1.5)

    def _is_qty_only(text: str) -> bool:
        stripped = text.strip()
        return bool(
            re.fullmatch(r"[xX×*]\s*\d+", stripped)
            or re.fullmatch(r"\d+\s*(?:份|个|瓶|杯|件|盒)", stripped)
        )

    anchor_ys = [_center(anchor_box)[1] for anchor_box, _ in anchors]
    anchor_x1s = [_bounds(anchor_box)[0] for anchor_box, _ in anchors]
    has_same_row_name: list[bool] = [
        any(
            _center(box)[0] < ax1
            and abs(_center(box)[1] - ay) <= row_tolerance
            and not _is_qty_only(box.text)
            for box in candidates
        )
        for ay, ax1 in zip(anchor_ys, anchor_x1s)
    ]

    for box in candidates:
        box_center_x, box_center_y = _center(box)
        chosen_idx: int | None = None
        best_same_row_dist: float | None = None
        for idx, (ay, ax1) in enumerate(zip(anchor_ys, anchor_x1s)):
            if box_center_x >= ax1:
                continue
            dist = abs(ay - box_center_y)
            if dist <= row_tolerance and (
                best_same_row_dist is None or dist < best_same_row_dist
            ):
                best_same_row_dist = dist
                chosen_idx = idx

        if chosen_idx is None:
            above_idx: int | None = None
            below_idx: int | None = None
            for idx, (ay, ax1) in enumerate(zip(anchor_ys, anchor_x1s)):
                if box_center_x >= ax1:
                    continue
                if ay < box_center_y:
                    above_idx = idx
                elif below_idx is None:
                    below_idx = idx

            if above_idx is not None and has_same_row_name[above_idx]:
                if (box_center_y - anchor_ys[above_idx]) <= max_distance and (
                    below_idx is None
                    or has_same_row_name[below_idx]
                    or (
                        box_center_y - anchor_ys[above_idx]
                        <= anchor_ys[below_idx] - box_center_y
                    )
                ):
                    chosen_idx = above_idx
            if chosen_idx is None and below_idx is not None:
                if (anchor_ys[below_idx] - box_center_y) <= max_distance:
                    chosen_idx = below_idx
            if chosen_idx is None and above_idx is not None:
                if (box_center_y - anchor_ys[above_idx]) <= upper_tolerance:
                    chosen_idx = above_idx

        if chosen_idx is not None:
            assignments[id(anchors[chosen_idx][0])].append(box)

    items: list[OcrItemOut] = []
    for anchor_box, cents in anchors:
        assigned = sorted(
            assignments[id(anchor_box)],
            key=lambda box: (_center(box)[1], _bounds(box)[0]),
        )
        name, quantity = _merge_item_text(assigned)
        name = _clean_item_name(name)
        if _is_noise_name(name):
            continue
        scores = [anchor_box.score] + [box.score for box in assigned]
        confidence = _clamp_confidence(sum(scores) / len(scores))
        items.append(
            OcrItemOut(
                name=name,
                quantity=quantity,
                price_cents=cents,
                confidence=confidence,
            )
        )

    extra_fee = sum(fee.amount_cents for fee in fees) - sum(
        discount.amount_cents for discount in discounts
    )
    diff_cents = (
        (sum(item.price_cents for item in items) + extra_fee - detected_total)
        if detected_total is not None
        else None
    )

    return OcrResponse(
        detected_mode="takeout",
        items=items,
        detected_fees=fees,
        detected_discounts=discounts,
        detected_extra_fee_cents=extra_fee,
        detected_total_cents=detected_total,
        diff_cents=diff_cents,
        raw_lines=[row.text for row in rows],
    )


def parse_ocr_boxes(
    boxes: list[OcrTextBox],
    img_w: int,
    img_h: int,
    mode: Literal["auto", "receipt", "takeout"] = "auto",
) -> OcrResponse:
    """把 OCR 文本框解析成结构化的账单/分账数据。"""
    width = max(int(img_w), 1)
    height = max(int(img_h), 1)
    usable = [
        box for box in boxes if str(box.text).strip() and len(box.box) >= 1
    ]
    median_height = _median_height(usable)
    tolerance = max(12.0, median_height * 0.6)
    rows = _cluster_rows(usable, tolerance)

    resolved_mode: Literal["receipt", "takeout"]
    if mode == "takeout":
        resolved_mode = "takeout"
    elif mode == "receipt":
        resolved_mode = "receipt"
    else:
        resolved_mode = "takeout" if _detect_takeout_mode(usable) else "receipt"

    if resolved_mode == "takeout":
        return _parse_takeout(usable, width, height, rows, median_height)
    return _parse_receipt(usable, width, height, rows)
