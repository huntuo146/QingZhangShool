"""周期账单 / 固定收支模板路由：/api/v1/recurring/*。"""

from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import RecurringRule, User
from app.schemas.bills import BillOut
from app.schemas.recurring import (
    ApplyDueResponse,
    RecurringListResponse,
    RecurringRuleCreate,
    RecurringRuleOut,
    RecurringRuleUpdate,
)
from app.services.recurring_service import (
    apply_due_rules,
    compute_next_run_date,
    trigger_rule,
)

router = APIRouter(prefix="/api/v1/recurring", tags=["recurring"])


def _today():
    return datetime.now(timezone.utc).date()


def _get_owned_rule(db: Session, rule_id: int, user_id: int) -> RecurringRule:
    rule = db.scalar(
        select(RecurringRule).where(
            RecurringRule.id == rule_id,
            RecurringRule.user_id == user_id,
        )
    )
    if rule is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="周期规则不存在",
        )
    return rule


@router.get("", response_model=RecurringListResponse)
def list_recurring_rules(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> RecurringListResponse:
    """列出当前用户全部周期规则与今日到期数量。"""
    today = _today()
    rules = db.scalars(
        select(RecurringRule)
        .where(RecurringRule.user_id == current_user.id)
        .order_by(RecurringRule.next_run_date.asc(), RecurringRule.id.asc())
    ).all()
    due_count = int(
        db.scalar(
            select(func.count())
            .select_from(RecurringRule)
            .where(
                RecurringRule.user_id == current_user.id,
                RecurringRule.is_active.is_(True),
                RecurringRule.next_run_date <= today,
            )
        )
        or 0
    )
    return RecurringListResponse(
        items=[RecurringRuleOut.model_validate(rule) for rule in rules],
        due_count=due_count,
    )


@router.post("", response_model=RecurringRuleOut, status_code=status.HTTP_201_CREATED)
def create_recurring_rule(
    payload: RecurringRuleCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> RecurringRuleOut:
    """新建周期规则；未传 next_run_date 时按今天自动推算最近触发日。"""
    rule = RecurringRule(
        user_id=current_user.id,
        direction=payload.direction,
        amount_cents=payload.amount_cents,
        category=payload.category,
        merchant=payload.merchant,
        item_desc=payload.item_desc,
        note=payload.note,
        frequency=payload.frequency,
        day_of_period=payload.day_of_period,
        next_run_date=payload.next_run_date
        or compute_next_run_date(
            payload.frequency, payload.day_of_period, _today()
        ),
        is_active=True,
        last_generated_date=None,
    )
    db.add(rule)
    db.commit()
    db.refresh(rule)
    return RecurringRuleOut.model_validate(rule)


@router.post("/apply-due", response_model=ApplyDueResponse)
def apply_due(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ApplyDueResponse:
    """把全部到期启用规则幂等写入账单。"""
    created_count, created_bill_ids = apply_due_rules(
        db, current_user.id, _today()
    )
    return ApplyDueResponse(
        created_count=created_count,
        created_bill_ids=created_bill_ids,
    )


@router.post("/{rule_id}/trigger", response_model=BillOut)
def trigger_recurring_rule(
    rule_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> BillOut:
    """手动立即生成一笔周期账单。"""
    rule = _get_owned_rule(db, rule_id, current_user.id)
    transaction = trigger_rule(db, rule)
    return BillOut.model_validate(transaction)


@router.patch("/{rule_id}", response_model=RecurringRuleOut)
def update_recurring_rule(
    rule_id: int,
    payload: RecurringRuleUpdate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> RecurringRuleOut:
    """局部更新周期规则并校验频率与触发日范围。"""
    rule = _get_owned_rule(db, rule_id, current_user.id)
    updates = payload.model_dump(exclude_unset=True)

    effective_frequency = updates.get("frequency") or rule.frequency
    effective_day = (
        updates["day_of_period"]
        if updates.get("day_of_period") is not None
        else rule.day_of_period
    )
    max_day = 28 if effective_frequency == "monthly" else 7
    if not 1 <= int(effective_day) <= max_day:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"{effective_frequency} 频率下 day_of_period 必须在 1-{max_day} 之间",
        )

    for field in (
        "amount_cents",
        "category",
        "merchant",
        "item_desc",
        "note",
        "frequency",
        "day_of_period",
        "next_run_date",
        "is_active",
    ):
        if field not in updates:
            continue
        value = updates[field]
        if value is None:
            continue
        setattr(rule, field, value)

    rule.frequency = effective_frequency
    rule.day_of_period = int(effective_day)
    if "next_run_date" not in updates or updates.get("next_run_date") is None:
        if "frequency" in updates or "day_of_period" in updates:
            rule.next_run_date = compute_next_run_date(
                rule.frequency, rule.day_of_period, _today()
            )

    db.commit()
    db.refresh(rule)
    return RecurringRuleOut.model_validate(rule)


@router.delete("/{rule_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_recurring_rule(
    rule_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除当前用户的周期规则。"""
    rule = _get_owned_rule(db, rule_id, current_user.id)
    db.delete(rule)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
