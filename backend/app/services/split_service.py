"""整数分 AA 分账、实时净额聚合与两阶段最少转账清账服务。"""

from __future__ import annotations

import json

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.i18n import (
    DEFAULT_CURRENCY,
    DEFAULT_LOCALE,
    currency_step_cents,
    format_split_share_text,
)
from app.db.models import SplitBill, SplitGroup, SplitItem, SplitSettlement
from app.schemas.splits import (
    GroupSettlementOut,
    SplitItemInput,
    SplitSettlementOut,
    TransferItemOut,
)


def _format_yuan(cents: int) -> str:
    """纯整数分格式化，避免浮点金额误差。"""
    sign = "-" if cents < 0 else ""
    value = abs(int(cents))
    return f"{sign}{value // 100}.{value % 100:02d}"


def calculate_bill_shares(
    items: list[SplitItemInput],
    extra_fee_cents: int,
    member_order: list[str],
    *,
    step_cents: int = 1,
) -> tuple[int, dict[str, int]]:
    """按整数步长精确分摊商品与附加费/满减（0 位小数币种步长为 100 分），返回 (实付总额, 每人应付)。"""
    if not member_order:
        raise ValueError("分账组成员列表为空")
    if not items:
        raise ValueError("至少需要一件商品")

    effective_step = (
        step_cents
        if step_cents > 1
        and int(extra_fee_cents) % step_cents == 0
        and all(int(item.price_cents) % step_cents == 0 for item in items)
        else 1
    )

    member_index = {name: index for index, name in enumerate(member_order)}
    subtotal = {name: 0 for name in member_order}

    for item in items:
        participants: list[str] = []
        for raw_participant in item.participants:
            participant = str(raw_participant).strip()
            if not participant:
                continue
            if participant not in member_index:
                raise ValueError(f"参与者 {participant} 不在分账组成员中")
            if participant not in participants:
                participants.append(participant)
        if not participants:
            raise ValueError("每个商品至少需要 1 位参与者")

        ordered = sorted(participants, key=lambda name: member_index[name])
        price_units = int(item.price_cents) // effective_step
        base, remainder = divmod(price_units, len(ordered))
        for index, member in enumerate(ordered):
            subtotal[member] += (base + (1 if index < remainder else 0)) * effective_step

    items_sum = sum(subtotal.values())
    total_cents = items_sum + int(extra_fee_cents)
    if total_cents <= 0:
        raise ValueError("扣除优惠后的实付总金额必须大于 0")

    per_person = dict(subtotal)
    if extra_fee_cents != 0 and items_sum > 0:
        active = [member for member in member_order if subtotal[member] > 0]
        sign = 1 if extra_fee_cents > 0 else -1
        abs_extra_units = abs(int(extra_fee_cents)) // effective_step
        allocated: dict[str, int] = {}
        remainders: dict[str, int] = {}
        for member in active:
            quotient, remainder = divmod(
                abs_extra_units * subtotal[member], items_sum
            )
            allocated[member] = quotient
            remainders[member] = remainder
        remaining = abs_extra_units - sum(allocated.values())
        if remaining > 0:
            ranked = sorted(
                active,
                key=lambda member: (-remainders[member], member_index[member]),
            )
            for member in ranked[:remaining]:
                allocated[member] += 1
        for member in active:
            per_person[member] += sign * allocated[member] * effective_step

    result = {member: per_person.get(member, 0) for member in member_order}
    if sum(result.values()) != total_cents:
        raise ValueError("分账金额守恒校验失败")
    if any(value < 0 for value in result.values()):
        raise ValueError("分账金额出现负数")
    return total_cents, result


def compute_min_transfers(
    net_balances: dict[str, int],
    member_order: list[str] | None = None,
) -> list[TransferItemOut]:
    """两阶段最少现金流清账：先精确对冲，再贪心最大额配对。"""
    if sum(int(value) for value in net_balances.values()) != 0:
        raise ValueError("净额之和必须为 0")

    order = list(member_order or [])
    for member in sorted(net_balances):
        if member not in order:
            order.append(member)
    order_index = {member: index for index, member in enumerate(order)}
    fallback_index = len(order) + 1

    balances = {
        member: int(value)
        for member, value in net_balances.items()
        if int(value) != 0
    }
    transfers: list[TransferItemOut] = []

    debtors = sorted(
        [member for member, value in balances.items() if value < 0],
        key=lambda member: order_index.get(member, fallback_index),
    )
    creditors = sorted(
        [member for member, value in balances.items() if value > 0],
        key=lambda member: order_index.get(member, fallback_index),
    )
    credits_by_amount: dict[int, list[str]] = {}
    for creditor in creditors:
        credits_by_amount.setdefault(balances[creditor], []).append(creditor)

    used_creditors: set[str] = set()
    for debtor in debtors:
        debt = -balances[debtor]
        for creditor in credits_by_amount.get(debt, []):
            if creditor in used_creditors or balances[creditor] != debt:
                continue
            used_creditors.add(creditor)
            transfers.append(
                TransferItemOut(
                    from_member=debtor,
                    to_member=creditor,
                    amount_cents=debt,
                )
            )
            balances[debtor] = 0
            balances[creditor] = 0
            break

    while True:
        active_debtors = [member for member, value in balances.items() if value < 0]
        active_creditors = [member for member, value in balances.items() if value > 0]
        if not active_debtors or not active_creditors:
            break
        debtor = min(
            active_debtors,
            key=lambda member: (balances[member], order_index.get(member, fallback_index)),
        )
        creditor = min(
            active_creditors,
            key=lambda member: (-balances[member], order_index.get(member, fallback_index)),
        )
        amount = min(-balances[debtor], balances[creditor])
        transfers.append(
            TransferItemOut(
                from_member=debtor,
                to_member=creditor,
                amount_cents=amount,
            )
        )
        balances[debtor] += amount
        balances[creditor] -= amount

    if any(value != 0 for value in balances.values()):
        raise ValueError("转账后仍有未清零余额")
    return transfers


def _load_group_items(db: Session, bill_id: int) -> list[SplitItem]:
    return list(
        db.scalars(
            select(SplitItem)
            .where(SplitItem.bill_id == bill_id)
            .order_by(SplitItem.id.asc())
        ).all()
    )


def compute_group_settlement(
    db: Session,
    user_id: int,
    group: SplitGroup,
    *,
    locale: str = DEFAULT_LOCALE,
    currency_code: str = DEFAULT_CURRENCY,
) -> GroupSettlementOut:
    """实时聚合未结清账单与未归档还款，产出最少转账清账方案。"""
    step_cents = currency_step_cents(currency_code)
    members = [str(member) for member in json.loads(group.members_json or "[]")]
    member_order = list(members)
    balances = {member: 0 for member in member_order}

    bills = list(
        db.scalars(
            select(SplitBill)
            .where(
                SplitBill.user_id == user_id,
                SplitBill.group_id == group.id,
                SplitBill.is_settled.is_(False),
            )
            .order_by(SplitBill.bill_date.asc(), SplitBill.id.asc())
        ).all()
    )

    naive_transfer_count = 0
    unsettled_total_cents = 0
    for bill in bills:
        items = _load_group_items(db, bill.id)
        item_inputs = [
            SplitItemInput(
                name=item.name,
                quantity=item.quantity,
                price_cents=item.price_cents,
                participants=json.loads(item.participants_json or "[]"),
            )
            for item in items
        ]
        total_cents, shares = calculate_bill_shares(
            item_inputs, bill.extra_fee_cents, member_order, step_cents=step_cents
        )
        if bill.payer_name not in balances:
            balances[bill.payer_name] = 0
        balances[bill.payer_name] += total_cents
        for member in member_order:
            balances[member] -= shares.get(member, 0)
        naive_transfer_count += sum(
            1
            for member, share in shares.items()
            if member != bill.payer_name and share > 0
        )
        unsettled_total_cents += total_cents

    settlements = list(
        db.scalars(
            select(SplitSettlement)
            .where(
                SplitSettlement.user_id == user_id,
                SplitSettlement.group_id == group.id,
                SplitSettlement.is_archived.is_(False),
            )
            .order_by(
                SplitSettlement.settled_at.asc(),
                SplitSettlement.id.asc(),
            )
        ).all()
    )
    for settlement in settlements:
        balances[settlement.from_member] = (
            balances.get(settlement.from_member, 0) + settlement.amount_cents
        )
        balances[settlement.to_member] = (
            balances.get(settlement.to_member, 0) - settlement.amount_cents
        )

    net_balances = {member: balances.get(member, 0) for member in member_order}
    transfers = compute_min_transfers(net_balances, member_order=member_order)

    recorded_settlements = [
        SplitSettlementOut(
            id=settlement.id,
            group_id=settlement.group_id,
            from_member=settlement.from_member,
            to_member=settlement.to_member,
            amount_cents=settlement.amount_cents,
            is_archived=settlement.is_archived,
            settled_at=settlement.settled_at,
        )
        for settlement in settlements
    ]

    share_text = format_split_share_text(
        group_name=group.name,
        bill_count=len(bills),
        unsettled_total_cents=unsettled_total_cents,
        transfers=[
            (t.from_member, t.to_member, t.amount_cents) for t in transfers
        ],
        naive_transfer_count=naive_transfer_count,
        locale=locale,
        currency_code=currency_code,
    )

    return GroupSettlementOut(
        group_id=group.id,
        group_name=group.name,
        unsettled_bill_count=len(bills),
        unsettled_total_cents=unsettled_total_cents,
        net_balances=net_balances,
        transfers=transfers,
        naive_transfer_count=naive_transfer_count,
        optimized_transfer_count=len(transfers),
        recorded_settlements=recorded_settlements,
        share_text=share_text,
    )
