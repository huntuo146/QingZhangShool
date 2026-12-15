"""周期账单调度服务：推算触发日、到期幂等入账与手动触发。"""

from __future__ import annotations

import hashlib
import uuid
from datetime import date, datetime, time, timedelta, timezone

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import RecurringRule, Transaction

MAX_CATCH_UP_PER_RULE = 12


def _utc_today() -> date:
    return datetime.now(timezone.utc).date()


def compute_next_run_date(
    frequency: str, day_of_period: int, today: date | None = None
) -> date:
    """按今天自动推算最近一个触发日（含今天）。"""
    reference = today or _utc_today()
    if frequency == "monthly":
        day = min(max(1, int(day_of_period)), 28)
        candidate = date(reference.year, reference.month, day)
        if candidate < reference:
            if reference.month == 12:
                candidate = date(reference.year + 1, 1, day)
            else:
                candidate = date(reference.year, reference.month + 1, day)
        return candidate
    weekday = min(max(1, int(day_of_period)), 7)
    delta = (weekday - reference.isoweekday()) % 7
    return reference + timedelta(days=delta)


def advance_run_date(frequency: str, day_of_period: int, current: date) -> date:
    """把触发日推进一个周期。"""
    if frequency == "monthly":
        day = min(max(1, int(day_of_period)), 28)
        if current.month == 12:
            return date(current.year + 1, 1, day)
        return date(current.year, current.month + 1, day)
    return current + timedelta(days=7)


def _recurring_dedup_hash(rule_id: int, due_date: date) -> str:
    return hashlib.sha256(
        f"recurring:{rule_id}:{due_date.isoformat()}".encode("utf-8")
    ).hexdigest()


def _build_transaction(
    rule: RecurringRule,
    due_date: date,
    dedup_hash: str,
) -> Transaction:
    return Transaction(
        user_id=rule.user_id,
        occurred_at=datetime(
            due_date.year,
            due_date.month,
            due_date.day,
            12,
            0,
            tzinfo=timezone.utc,
        ),
        direction=rule.direction,
        amount_cents=rule.amount_cents,
        category=rule.category,
        merchant=rule.merchant,
        item_desc=rule.item_desc,
        note=rule.note,
        source="recurring",
        dedup_hash=dedup_hash,
        tags_json="[]",
        is_demo=False,
    )


def apply_due_rules(
    db: Session, user_id: int, today: date | None = None
) -> tuple[int, list[int]]:
    """把所有到期启用规则幂等写入 transactions，单条规则最多补 12 期。"""
    reference = today or _utc_today()
    rules = list(
        db.scalars(
            select(RecurringRule)
            .where(
                RecurringRule.user_id == user_id,
                RecurringRule.is_active.is_(True),
                RecurringRule.next_run_date <= reference,
            )
            .order_by(RecurringRule.next_run_date.asc(), RecurringRule.id.asc())
        ).all()
    )
    created_ids: list[int] = []
    for rule in rules:
        processed = 0
        while rule.next_run_date <= reference and processed < MAX_CATCH_UP_PER_RULE:
            due_date = rule.next_run_date
            dedup_hash = _recurring_dedup_hash(rule.id, due_date)
            existing_id = db.scalar(
                select(Transaction.id).where(
                    Transaction.user_id == user_id,
                    Transaction.source == "recurring",
                    Transaction.dedup_hash == dedup_hash,
                )
            )
            if existing_id is None:
                transaction = _build_transaction(rule, due_date, dedup_hash)
                db.add(transaction)
                db.flush()
                created_ids.append(transaction.id)
            rule.last_generated_date = due_date
            rule.next_run_date = advance_run_date(
                rule.frequency, rule.day_of_period, due_date
            )
            processed += 1
    db.commit()
    return len(created_ids), created_ids


def trigger_rule(db: Session, rule: RecurringRule) -> Transaction:
    """手动立即生成一笔周期账单，不推进下次触发日。"""
    today = _utc_today()
    dedup_hash = hashlib.sha256(
        f"recurring-trigger:{rule.id}:{uuid.uuid4().hex}".encode("utf-8")
    ).hexdigest()
    transaction = _build_transaction(rule, today, dedup_hash)
    db.add(transaction)
    rule.last_generated_date = today
    db.flush()
    db.commit()
    db.refresh(transaction)
    return transaction
