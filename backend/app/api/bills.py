"""账单导入 / 手写收支 / 自定义分类 / 月度预算路由。"""

from __future__ import annotations

import csv
import io
import json
import uuid
from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, File, Header, HTTPException, Query, Response, UploadFile, status
from sqlalchemy import func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.i18n import get_currency_meta, resolve_default_currency
from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import (
    Budget,
    CategoryBudget,
    CustomCategory,
    MerchantCategoryRule,
    Transaction,
    User,
)
from app.schemas.bills import (
    BatchDeleteRequest,
    BatchDeleteResponse,
    BatchUpdateRequest,
    BatchUpdateResponse,
    BillCreateRequest,
    BillListResponse,
    BillOut,
    BillPatchRequest,
    BillPatchResponse,
    BudgetOut,
    BudgetUpsertRequest,
    CategoriesResponse,
    CategoryBudgetOut,
    CategoryBudgetUpsertRequest,
    CustomCategoryCreate,
    CustomCategoryOut,
    ImportResult,
    clean_tag,
    normalize_tags,
)
from app.services.bill_parser import parse_bill_path
from app.services.categorizer import EXPENSE_CATEGORIES, INCOME_CATEGORIES, HybridCategorizer
from app.services.ephemeral_upload import (
    MAX_BILL_UPLOAD_BYTES,
    BillFileTooLargeError,
    ephemeral_bill_upload,
)

router = APIRouter(prefix="/api/v1", tags=["bills"])

MAX_UPLOAD_BYTES = MAX_BILL_UPLOAD_BYTES
DEFAULT_BUDGET_CENTS = 150_000
MONTH_PATTERN = r"^\d{4}-(0[1-9]|1[0-2])$"
HISTORY_SAMPLE_LIMIT = 200

_categorizer = HybridCategorizer()


def _ensure_utc(value: datetime) -> datetime:
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


def _month_bounds(month: str) -> tuple[datetime, datetime]:
    year, month_number = (int(part) for part in month.split("-"))
    try:
        start = datetime(year, month_number, 1, tzinfo=timezone.utc)
        if month_number == 12:
            end = datetime(year + 1, 1, 1, tzinfo=timezone.utc)
        else:
            end = datetime(year, month_number + 1, 1, tzinfo=timezone.utc)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="月份超出可用范围",
        ) from exc
    return start, end


def _load_user_rules(db: Session, user_id: int) -> dict[str, str]:
    rules = db.scalars(
        select(MerchantCategoryRule)
        .where(MerchantCategoryRule.user_id == user_id)
        .order_by(MerchantCategoryRule.id.asc())
    ).all()
    return {rule.merchant_pattern: rule.category for rule in rules}


def _load_user_history(db: Session, user_id: int) -> list[tuple[str, str]]:
    rows = db.execute(
        select(Transaction.merchant, Transaction.item_desc, Transaction.category)
        .where(
            Transaction.user_id == user_id,
            Transaction.direction == "expense",
            Transaction.is_demo.is_(False),
        )
        .order_by(Transaction.occurred_at.desc(), Transaction.id.desc())
        .limit(HISTORY_SAMPLE_LIMIT)
    ).all()
    return [
        (f"{merchant} {item_desc}".strip(), category)
        for merchant, item_desc, category in rows
        if category
    ]


def _get_owned_bill(db: Session, bill_id: int, user_id: int) -> Transaction:
    bill = db.scalar(
        select(Transaction).where(
            Transaction.id == bill_id,
            Transaction.user_id == user_id,
        )
    )
    if bill is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="账单不存在")
    return bill


def _parse_bill_tags(raw: str | None) -> list[str]:
    try:
        parsed = json.loads(raw or "[]")
    except (TypeError, ValueError):
        return []
    return normalize_tags(parsed if isinstance(parsed, list) else [])


def _csv_safe_cell(value: object) -> str:
    """防 CSV 公式注入：危险起始字符前加单引号。"""
    text = "" if value is None else str(value)
    if text[:1] in {"=", "+", "-", "@", "\t", "\r"}:
        return "'" + text
    return text


def _format_amount_yuan(cents: int) -> str:
    value = abs(int(cents))
    sign = "-" if int(cents) < 0 else ""
    return f"{sign}{value // 100}.{value % 100:02d}"


def _get_owned_custom_category(
    db: Session, category_id: int, user_id: int
) -> CustomCategory:
    category = db.scalar(
        select(CustomCategory).where(
            CustomCategory.id == category_id,
            CustomCategory.user_id == user_id,
        )
    )
    if category is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="分类不存在")
    return category


@router.post("/bills/import", response_model=ImportResult)
def import_bills(
    file: UploadFile = File(...),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ImportResult:
    """导入微信 / 支付宝 / 标准账单（最大 50MB），流式解析完成后即刻销毁原始临时文件。"""
    try:
        with ephemeral_bill_upload(file, max_bytes=MAX_UPLOAD_BYTES) as temp_path:
            parsed = parse_bill_path(file.filename or "", temp_path)
    except (BillFileTooLargeError, ValueError) as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)
        ) from exc

    user_rules = _load_user_rules(db, current_user.id)
    user_history = _load_user_history(db, current_user.id)

    existing_hashes = set(
        db.scalars(
            select(Transaction.dedup_hash).where(
                Transaction.user_id == current_user.id,
                Transaction.source == parsed.detected_source,
            )
        ).all()
    )
    seen_hashes = set(existing_hashes)

    imported_count = 0
    duplicate_count = 0
    for record in parsed.records:
        if record.dedup_hash in seen_hashes:
            duplicate_count += 1
            continue
        seen_hashes.add(record.dedup_hash)
        category = _categorizer.predict(
            record.merchant,
            record.item_desc,
            record.direction,
            user_rules=user_rules or None,
            user_history=user_history or None,
        )
        db.add(
            Transaction(
                user_id=current_user.id,
                occurred_at=record.occurred_at,
                direction=record.direction,
                amount_cents=record.amount_cents,
                merchant=record.merchant,
                item_desc=record.item_desc,
                category=category,
                note=record.note,
                source=parsed.detected_source,
                currency=record.currency,
                dedup_hash=record.dedup_hash,
                is_demo=False,
            )
        )
        imported_count += 1

    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="账单导入发生冲突，请重试",
        ) from exc

    return ImportResult(
        detected_source=parsed.detected_source,
        imported_count=imported_count,
        duplicate_count=duplicate_count,
        skipped_count=parsed.skipped_count,
        skipped_reasons=parsed.skipped_reasons,
    )


@router.get("/bills", response_model=BillListResponse)
def list_bills(
    month: str | None = Query(default=None, pattern=MONTH_PATTERN),
    category: str | None = None,
    direction: Literal["expense", "income"] | None = None,
    tag: str | None = None,
    keyword: str | None = None,
    min_amount_cents: int | None = Query(default=None, ge=0),
    max_amount_cents: int | None = Query(default=None, ge=0),
    limit: int = Query(default=50, ge=1, le=200),
    offset: int = Query(default=0, ge=0),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BillListResponse:
    """按月份 / 分类 / 方向 / 标签 / 关键词 / 金额区间筛选当前用户账单。"""
    filters = [Transaction.user_id == current_user.id]
    if month:
        start, end = _month_bounds(month)
        filters.append(Transaction.occurred_at >= start)
        filters.append(Transaction.occurred_at < end)
    if category:
        filters.append(Transaction.category == category)
    if direction:
        filters.append(Transaction.direction == direction)

    bills = list(
        db.scalars(
        select(Transaction)
        .where(*filters)
        .order_by(Transaction.occurred_at.desc(), Transaction.id.desc())
        ).all()
    )

    cleaned_tag = clean_tag(tag) if tag is not None else ""
    if cleaned_tag:
        bills = [
            bill for bill in bills
            if cleaned_tag in _parse_bill_tags(bill.tags_json)
        ]
    keyword_text = (keyword or "").strip().lower()
    if keyword_text:
        def _matches_keyword(bill: Transaction) -> bool:
            haystack = " ".join(
                [
                    bill.merchant or "",
                    bill.item_desc or "",
                    bill.note or "",
                    bill.category or "",
                ]
            ).lower()
            return keyword_text in haystack

        bills = [bill for bill in bills if _matches_keyword(bill)]
    if min_amount_cents is not None:
        bills = [
            bill for bill in bills if int(bill.amount_cents) >= min_amount_cents
        ]
    if max_amount_cents is not None:
        bills = [
            bill for bill in bills if int(bill.amount_cents) <= max_amount_cents
        ]

    total = len(bills)
    page = bills[offset : offset + limit]
    return BillListResponse(
        total=total,
        items=[BillOut.model_validate(bill) for bill in page],
    )


@router.post("/bills", response_model=BillOut, status_code=status.HTTP_201_CREATED)
def create_bill(
    payload: BillCreateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BillOut:
    """手写自定义收支。"""
    occurred_at = (
        _ensure_utc(payload.occurred_at)
        if payload.occurred_at is not None
        else datetime.now(timezone.utc)
    )
    bill = Transaction(
        user_id=current_user.id,
        occurred_at=occurred_at,
        direction=payload.direction,
        amount_cents=payload.amount_cents,
        merchant=payload.merchant,
        item_desc=payload.item_desc,
        category=payload.category,
        note=payload.note,
        currency=payload.currency,
        tags_json=json.dumps(payload.tags, ensure_ascii=False),
        source="manual",
        dedup_hash=uuid.uuid4().hex,
        is_demo=False,
    )
    db.add(bill)
    db.commit()
    db.refresh(bill)
    return BillOut.model_validate(bill)


@router.get("/bills/tags", response_model=list[str])
def list_bill_tags(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[str]:
    """返回当前用户已使用标签，按使用频次降序、同频次字典序排列。"""
    rows = db.scalars(
        select(Transaction.tags_json).where(
            Transaction.user_id == current_user.id
        )
    ).all()
    counts: dict[str, int] = {}
    for raw in rows:
        for tag in _parse_bill_tags(raw):
            counts[tag] = counts.get(tag, 0) + 1
    return sorted(counts, key=lambda item: (-counts[item], item))


@router.post("/bills/batch-update", response_model=BatchUpdateResponse)
def batch_update_bills(
    payload: BatchUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BatchUpdateResponse:
    """批量修改当前用户账单的分类与标签。"""
    if (
        payload.category is None
        and payload.add_tags is None
        and payload.replace_tags is None
    ):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="至少需要提供 category、add_tags 或 replace_tags 之一",
        )
    bills = list(
        db.scalars(
            select(Transaction).where(
                Transaction.user_id == current_user.id,
                Transaction.id.in_(payload.bill_ids),
            )
        ).all()
    )
    for bill in bills:
        if payload.category is not None:
            bill.category = payload.category
        if payload.replace_tags is not None:
            bill.tags_json = json.dumps(
                payload.replace_tags, ensure_ascii=False
            )
        elif payload.add_tags is not None:
            merged = normalize_tags(
                _parse_bill_tags(bill.tags_json) + payload.add_tags
            )
            bill.tags_json = json.dumps(merged, ensure_ascii=False)
    db.commit()
    return BatchUpdateResponse(updated_count=len(bills))


@router.post("/bills/batch-delete", response_model=BatchDeleteResponse)
def batch_delete_bills(
    payload: BatchDeleteRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BatchDeleteResponse:
    """批量删除当前用户账单。"""
    bills = list(
        db.scalars(
            select(Transaction).where(
                Transaction.user_id == current_user.id,
                Transaction.id.in_(payload.bill_ids),
            )
        ).all()
    )
    for bill in bills:
        db.delete(bill)
    db.commit()
    return BatchDeleteResponse(deleted_count=len(bills))


@router.get("/bills/export")
def export_bills(
    month: str | None = Query(default=None, pattern=MONTH_PATTERN),
    include_demo: bool = Query(default=False),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """导出当前用户账单为 UTF-8 BOM CSV，并防公式注入。"""
    filters = [Transaction.user_id == current_user.id]
    if not include_demo:
        filters.append(Transaction.is_demo.is_(False))
    if month:
        start, end = _month_bounds(month)
        filters.append(Transaction.occurred_at >= start)
        filters.append(Transaction.occurred_at < end)

    bills = list(
        db.scalars(
            select(Transaction)
            .where(*filters)
            .order_by(Transaction.occurred_at.asc(), Transaction.id.asc())
        ).all()
    )

    buffer = io.StringIO()
    writer = csv.writer(buffer)
    writer.writerow(
        [
            "日期",
            "收支方向",
            "金额(元)",
            "分类",
            "商户",
            "商品说明",
            "标签",
            "备注",
            "来源",
            "币种",
        ]
    )
    for bill in bills:
        occurred = _ensure_utc(bill.occurred_at)
        tags_text = ";".join(_parse_bill_tags(bill.tags_json))
        writer.writerow(
            [
                _csv_safe_cell(occurred.strftime("%Y-%m-%d %H:%M:%S")),
                _csv_safe_cell("支出" if bill.direction == "expense" else "收入"),
                _format_amount_yuan(bill.amount_cents),
                _csv_safe_cell(bill.category),
                _csv_safe_cell(bill.merchant),
                _csv_safe_cell(bill.item_desc),
                _csv_safe_cell(tags_text),
                _csv_safe_cell(bill.note),
                _csv_safe_cell(bill.source),
                _csv_safe_cell(bill.currency or ""),
            ]
        )

    month_suffix = f"-{month}" if month else ""
    filename = f"campus-ledger-bills{month_suffix}.csv"
    return Response(
        content=("\ufeff" + buffer.getvalue()).encode("utf-8"),
        media_type="text/csv; charset=utf-8",
        headers={
            "Content-Disposition": f'attachment; filename="{filename}"'
        },
    )


@router.patch("/bills/{bill_id}", response_model=BillPatchResponse)
def patch_bill(
    bill_id: int,
    payload: BillPatchRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BillPatchResponse:
    """局部更新账单，可学习商户规则并回刷历史账单。"""
    bill = _get_owned_bill(db, bill_id, current_user.id)

    updates = payload.model_dump(exclude_unset=True)
    for field in (
        "occurred_at",
        "direction",
        "amount_cents",
        "merchant",
        "item_desc",
        "category",
        "note",
    ):
        value = updates.get(field)
        if value is None:
            continue
        if field == "occurred_at":
            value = _ensure_utc(value)
        setattr(bill, field, value)
    if "tags" in updates and updates.get("tags") is not None:
        bill.tags_json = json.dumps(updates["tags"], ensure_ascii=False)
    if payload.clear_currency:
        bill.currency = None
    elif "currency" in updates:
        bill.currency = updates["currency"]
    db.flush()

    merchant_value = (bill.merchant or "").strip()
    if payload.remember_rule and merchant_value and bill.category:
        rule = db.scalar(
            select(MerchantCategoryRule).where(
                MerchantCategoryRule.user_id == current_user.id,
                MerchantCategoryRule.merchant_pattern == merchant_value,
            )
        )
        if rule is None:
            db.add(
                MerchantCategoryRule(
                    user_id=current_user.id,
                    merchant_pattern=merchant_value,
                    category=bill.category,
                )
            )
        else:
            rule.category = bill.category
            rule.updated_at = datetime.now(timezone.utc)

    retroactively_updated_count = 0
    if payload.apply_to_history and merchant_value:
        result = db.execute(
            update(Transaction)
            .where(
                Transaction.user_id == current_user.id,
                Transaction.id != bill.id,
                Transaction.merchant == merchant_value,
                Transaction.direction == bill.direction,
            )
            .values(category=bill.category)
            .execution_options(synchronize_session=False)
        )
        retroactively_updated_count = int(result.rowcount or 0)

    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="商户规则保存冲突，请重试",
        ) from exc
    db.refresh(bill)

    return BillPatchResponse(
        bill=BillOut.model_validate(bill),
        retroactively_updated_count=retroactively_updated_count,
    )


@router.delete("/bills/{bill_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_bill(
    bill_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除当前用户的一笔账单。"""
    bill = _get_owned_bill(db, bill_id, current_user.id)
    db.delete(bill)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/categories", response_model=CategoriesResponse)
def list_categories(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> CategoriesResponse:
    """返回预设分类与当前用户的自定义分类。"""
    custom_categories = db.scalars(
        select(CustomCategory)
        .where(CustomCategory.user_id == current_user.id)
        .order_by(CustomCategory.id.asc())
    ).all()
    return CategoriesResponse(
        expense_presets=list(EXPENSE_CATEGORIES),
        income_presets=list(INCOME_CATEGORIES),
        custom_categories=[
            CustomCategoryOut.model_validate(category)
            for category in custom_categories
        ],
    )


@router.post("/categories", response_model=CustomCategoryOut, status_code=status.HTTP_201_CREATED)
def create_category(
    payload: CustomCategoryCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> CustomCategoryOut:
    """新建自定义分类；与同方向预设或已有自定义分类重名返回 409。"""
    presets = (
        EXPENSE_CATEGORIES if payload.direction == "expense" else INCOME_CATEGORIES
    )
    if payload.name in presets:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="分类名称与预设分类重复",
        )

    existing_id = db.scalar(
        select(CustomCategory.id).where(
            CustomCategory.user_id == current_user.id,
            CustomCategory.direction == payload.direction,
            CustomCategory.name == payload.name,
        )
    )
    if existing_id is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="分类名称已存在",
        )

    category = CustomCategory(
        user_id=current_user.id,
        direction=payload.direction,
        name=payload.name,
    )
    db.add(category)
    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="分类名称已存在",
        ) from exc
    db.refresh(category)
    return CustomCategoryOut.model_validate(category)


@router.delete("/categories/{category_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_category(
    category_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除自定义分类；不会删除或修改任何历史账单。"""
    category = _get_owned_custom_category(db, category_id, current_user.id)
    db.delete(category)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/budget", response_model=BudgetOut)
def get_budget(
    month: str | None = Query(default=None, pattern=MONTH_PATTERN),
    x_default_currency: str | None = Header(default=None, alias="X-Default-Currency"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BudgetOut:
    """查询月度预算；未配置时按当前默认货币返回合理默认月预算（CNY 为 150000 分）。"""
    year_month = month or datetime.now(timezone.utc).strftime("%Y-%m")
    budget = db.scalar(
        select(Budget).where(
            Budget.user_id == current_user.id,
            Budget.year_month == year_month,
        )
    )
    if budget is None:
        default_currency = resolve_default_currency(header_value=x_default_currency)
        return BudgetOut(
            year_month=year_month,
            limit_cents=get_currency_meta(default_currency).default_budget_cents,
            is_default=True,
        )
    return BudgetOut(
        year_month=budget.year_month,
        limit_cents=budget.limit_cents,
        is_default=False,
    )


@router.put("/budget", response_model=BudgetOut)
def upsert_budget(
    payload: BudgetUpsertRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BudgetOut:
    """新增或更新 (user_id, year_month) 月度预算。"""
    budget = db.scalar(
        select(Budget).where(
            Budget.user_id == current_user.id,
            Budget.year_month == payload.year_month,
        )
    )
    if budget is None:
        budget = Budget(
            user_id=current_user.id,
            year_month=payload.year_month,
            limit_cents=payload.limit_cents,
        )
        db.add(budget)
    else:
        budget.limit_cents = payload.limit_cents
        budget.updated_at = datetime.now(timezone.utc)

    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="预算保存冲突，请重试",
        ) from exc
    db.refresh(budget)
    return BudgetOut(
        year_month=budget.year_month,
        limit_cents=budget.limit_cents,
        is_default=False,
    )


@router.get("/budgets/categories", response_model=list[CategoryBudgetOut])
def list_category_budgets(
    month: str | None = Query(default=None, pattern=MONTH_PATTERN),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[CategoryBudgetOut]:
    """查询指定月份（默认当前 UTC 月）的全部分类子预算。"""
    year_month = month or datetime.now(timezone.utc).strftime("%Y-%m")
    budgets = db.scalars(
        select(CategoryBudget)
        .where(
            CategoryBudget.user_id == current_user.id,
            CategoryBudget.year_month == year_month,
        )
        .order_by(CategoryBudget.category.asc(), CategoryBudget.id.asc())
    ).all()
    return [CategoryBudgetOut.model_validate(budget) for budget in budgets]


@router.put("/budgets/categories", response_model=CategoryBudgetOut)
def upsert_category_budget(
    payload: CategoryBudgetUpsertRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> CategoryBudgetOut:
    """按 (user_id, year_month, category) 幂等新增或更新分类子预算。"""
    budget = db.scalar(
        select(CategoryBudget).where(
            CategoryBudget.user_id == current_user.id,
            CategoryBudget.year_month == payload.year_month,
            CategoryBudget.category == payload.category,
        )
    )
    if budget is None:
        budget = CategoryBudget(
            user_id=current_user.id,
            year_month=payload.year_month,
            category=payload.category,
            limit_cents=payload.limit_cents,
        )
        db.add(budget)
    else:
        budget.limit_cents = payload.limit_cents
        budget.updated_at = datetime.now(timezone.utc)
    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="分类预算保存冲突，请重试",
        ) from exc
    db.refresh(budget)
    return CategoryBudgetOut.model_validate(budget)


@router.delete(
    "/budgets/categories/{budget_id}",
    status_code=status.HTTP_204_NO_CONTENT,
)
def delete_category_budget(
    budget_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """按当前用户删除一条分类子预算。"""
    budget = db.scalar(
        select(CategoryBudget).where(
            CategoryBudget.id == budget_id,
            CategoryBudget.user_id == current_user.id,
        )
    )
    if budget is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="分类预算不存在",
        )
    db.delete(budget)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
