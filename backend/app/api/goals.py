"""攒钱心愿单路由：/api/v1/goals/*。"""

from __future__ import annotations

from datetime import datetime, time, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import SavingsGoal, Transaction, User
from app.schemas.goals import (
    GoalContributeRequest,
    SavingsGoalCreate,
    SavingsGoalOut,
    SavingsGoalUpdate,
)

router = APIRouter(prefix="/api/v1/goals", tags=["goals"])


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def _recent_net_cents(db: Session, user_id: int) -> int:
    """返回近 30 天净结余总额（整数分）。"""
    today = datetime.now(timezone.utc).date()
    start = datetime.combine(
        today - timedelta(days=29), time.min, tzinfo=timezone.utc
    )
    end = datetime.combine(
        today + timedelta(days=1), time.min, tzinfo=timezone.utc
    )
    rows = db.execute(
        select(Transaction.direction, Transaction.amount_cents).where(
            Transaction.user_id == user_id,
            Transaction.occurred_at >= start,
            Transaction.occurred_at < end,
        )
    ).all()
    net_cents = 0
    for direction, amount_cents in rows:
        if direction == "income":
            net_cents += int(amount_cents)
        else:
            net_cents -= int(amount_cents)
    return net_cents


def _goal_out(goal: SavingsGoal, net_cents: int) -> SavingsGoalOut:
    target = int(goal.target_cents)
    saved = int(goal.saved_cents)
    progress_ratio = (
        round(min(max(saved, 0), target) / target, 4) if target > 0 else 0.0
    )
    estimated_days: int | None = None
    if not goal.is_completed and saved < target and net_cents > 0:
        remaining = target - saved
        estimated_days = (remaining * 30 + net_cents - 1) // net_cents
    return SavingsGoalOut(
        id=goal.id,
        name=goal.name,
        target_cents=target,
        saved_cents=saved,
        progress_ratio=progress_ratio,
        deadline_date=goal.deadline_date,
        note=goal.note,
        is_completed=goal.is_completed,
        estimated_days_to_reach=estimated_days,
        created_at=goal.created_at,
        updated_at=goal.updated_at,
    )


def _get_owned_goal(db: Session, goal_id: int, user_id: int) -> SavingsGoal:
    goal = db.scalar(
        select(SavingsGoal).where(
            SavingsGoal.id == goal_id,
            SavingsGoal.user_id == user_id,
        )
    )
    if goal is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="攒钱目标不存在",
        )
    return goal


@router.get("", response_model=list[SavingsGoalOut])
def list_goals(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[SavingsGoalOut]:
    """列出当前用户全部攒钱目标及预计达成天数。"""
    goals = db.scalars(
        select(SavingsGoal)
        .where(SavingsGoal.user_id == current_user.id)
        .order_by(SavingsGoal.id.desc())
    ).all()
    net_cents = _recent_net_cents(db, current_user.id)
    return [_goal_out(goal, net_cents) for goal in goals]


@router.post("", response_model=SavingsGoalOut, status_code=status.HTTP_201_CREATED)
def create_goal(
    payload: SavingsGoalCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SavingsGoalOut:
    """创建攒钱目标。"""
    goal = SavingsGoal(
        user_id=current_user.id,
        name=payload.name,
        target_cents=payload.target_cents,
        saved_cents=payload.saved_cents,
        deadline_date=payload.deadline_date,
        note=payload.note,
        is_completed=payload.saved_cents >= payload.target_cents,
    )
    db.add(goal)
    db.commit()
    db.refresh(goal)
    net_cents = _recent_net_cents(db, current_user.id)
    return _goal_out(goal, net_cents)


@router.patch("/{goal_id}", response_model=SavingsGoalOut)
def update_goal(
    goal_id: int,
    payload: SavingsGoalUpdate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SavingsGoalOut:
    """更新目标名称、目标金额、截止日期与备注，并重算完成状态。"""
    goal = _get_owned_goal(db, goal_id, current_user.id)
    updates = payload.model_dump(exclude_unset=True)
    for field in ("name", "target_cents", "deadline_date", "note"):
        if field not in updates:
            continue
        value = updates[field]
        if value is None and field != "deadline_date":
            continue
        setattr(goal, field, value)
    goal.is_completed = int(goal.saved_cents) >= int(goal.target_cents)
    goal.updated_at = _utc_now()
    db.commit()
    db.refresh(goal)
    net_cents = _recent_net_cents(db, current_user.id)
    return _goal_out(goal, net_cents)


@router.post("/{goal_id}/contribute", response_model=SavingsGoalOut)
def contribute_goal(
    goal_id: int,
    payload: GoalContributeRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SavingsGoalOut:
    """向目标存入/取出金额，saved_cents 不低于 0 并重算完成状态。"""
    goal = _get_owned_goal(db, goal_id, current_user.id)
    goal.saved_cents = max(0, int(goal.saved_cents) + int(payload.delta_cents))
    goal.is_completed = int(goal.saved_cents) >= int(goal.target_cents)
    goal.updated_at = _utc_now()
    db.commit()
    db.refresh(goal)
    net_cents = _recent_net_cents(db, current_user.id)
    return _goal_out(goal, net_cents)


@router.delete("/{goal_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_goal(
    goal_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除当前用户的攒钱目标。"""
    goal = _get_owned_goal(db, goal_id, current_user.id)
    db.delete(goal)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
