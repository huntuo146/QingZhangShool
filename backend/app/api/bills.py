"""账单导入 / 手写收支 / 自定义分类 / 月度预算路由。"""

from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, File, HTTPException, Query, Response, UploadFile, status
from sqlalchemy import func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import Budget, CustomCategory, MerchantCategoryRule, Transaction, User
from app.schemas.bills import (
    BillCreateRequest,
    BillListResponse,
    BillOut,
    BillPatchRequest,
    BillPatchResponse,
    BudgetOut,
    BudgetUpsertRequest,
    CategoriesResponse,
    CustomCategoryCreate,
    CustomCategoryOut,
    ImportResult,
)
from app.services.bill_parser import parse_bill_file
from app.services.categorizer import EXPENSE_CATEGORIES, INCOME_CATEGORIES, HybridCategorizer

router = APIRouter(prefix="/api/v1", tags=["bills"])

MAX_UPLOAD_BYTES = 10 * 1024 * 1024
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
    """导入微信 / 支付宝 / 标准账单，自动分类并按交易单号去重。"""
    content = file.file.read(MAX_UPLOAD_BYTES + 1)
    if len(content) > MAX_UPLOAD_BYTES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="账单文件超过 10MB 上限")

    try:
        parsed = parse_bill_file(file.filename or "", content)
    except ValueError as exc:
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
    limit: int = Query(default=50, ge=1, le=200),
    offset: int = Query(default=0, ge=0),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BillListResponse:
    """按月份 / 分类 / 方向筛选当前用户账单。"""
    filters = [Transaction.user_id == current_user.id]
    if month:
        start, end = _month_bounds(month)
        filters.append(Transaction.occurred_at >= start)
        filters.append(Transaction.occurred_at < end)
    if category:
        filters.append(Transaction.category == category)
    if direction:
        filters.append(Transaction.direction == direction)

    total = int(
        db.scalar(select(func.count()).select_from(Transaction).where(*filters)) or 0
    )
    bills = db.scalars(
        select(Transaction)
        .where(*filters)
        .order_by(Transaction.occurred_at.desc(), Transaction.id.desc())
        .offset(offset)
        .limit(limit)
    ).all()
    return BillListResponse(
        total=total,
        items=[BillOut.model_validate(bill) for bill in bills],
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
        source="manual",
        dedup_hash=uuid.uuid4().hex,
        is_demo=False,
    )
    db.add(bill)
    db.commit()
    db.refresh(bill)
    return BillOut.model_validate(bill)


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
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BudgetOut:
    """查询月度预算；未配置时返回默认 150000 分。"""
    year_month = month or datetime.now(timezone.utc).strftime("%Y-%m")
    budget = db.scalar(
        select(Budget).where(
            Budget.user_id == current_user.id,
            Budget.year_month == year_month,
        )
    )
    if budget is None:
        return BudgetOut(
            year_month=year_month,
            limit_cents=DEFAULT_BUDGET_CENTS,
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
