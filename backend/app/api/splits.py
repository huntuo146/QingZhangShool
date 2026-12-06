"""分账相关路由：图片 OCR、分账组、分账单、还款与整组清账。"""

from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, File, HTTPException, Query, Response, UploadFile, status
from sqlalchemy import func, select, update
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import SplitBill, SplitGroup, SplitItem, SplitSettlement, User
from app.schemas.splits import (
    GroupSettlementOut,
    OcrResponse,
    SettleAllResponse,
    SplitBillCreate,
    SplitBillOut,
    SplitGroupCreate,
    SplitGroupOut,
    SplitItemInput,
    SplitItemOut,
    SplitSettlementCreate,
    SplitSettlementOut,
)
from app.services.ocr_service import run_ocr_on_image
from app.services.split_service import calculate_bill_shares, compute_group_settlement

MAX_IMAGE_BYTES = 10 * 1024 * 1024

router = APIRouter(prefix="/api/v1/splits", tags=["splits"])


def _members_of(group: SplitGroup) -> list[str]:
    try:
        members = json.loads(group.members_json or "[]")
    except (TypeError, ValueError):
        members = []
    return [str(member) for member in members]


def _get_owned_group(db: Session, group_id: int, user_id: int) -> SplitGroup:
    group = db.scalar(
        select(SplitGroup).where(
            SplitGroup.id == group_id,
            SplitGroup.user_id == user_id,
        )
    )
    if group is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="分账组不存在",
        )
    return group


def _get_owned_bill(db: Session, bill_id: int, user_id: int) -> SplitBill:
    bill = db.scalar(
        select(SplitBill).where(
            SplitBill.id == bill_id,
            SplitBill.user_id == user_id,
        )
    )
    if bill is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="分账单不存在",
        )
    return bill


def _get_owned_settlement(
    db: Session, settlement_id: int, user_id: int
) -> SplitSettlement:
    settlement = db.scalar(
        select(SplitSettlement).where(
            SplitSettlement.id == settlement_id,
            SplitSettlement.user_id == user_id,
        )
    )
    if settlement is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="还款记录不存在",
        )
    return settlement


def _item_inputs(items: list[SplitItem]) -> list[SplitItemInput]:
    return [
        SplitItemInput(
            name=item.name,
            quantity=item.quantity,
            price_cents=item.price_cents,
            participants=json.loads(item.participants_json or "[]"),
        )
        for item in items
    ]


def _bill_out(
    bill: SplitBill, items: list[SplitItem], members: list[str]
) -> SplitBillOut:
    _, per_person_cents = calculate_bill_shares(
        _item_inputs(items), bill.extra_fee_cents, members
    )
    return SplitBillOut(
        id=bill.id,
        group_id=bill.group_id,
        title=bill.title,
        bill_date=bill.bill_date,
        payer_name=bill.payer_name,
        extra_fee_cents=bill.extra_fee_cents,
        total_cents=bill.total_cents,
        is_settled=bill.is_settled,
        is_demo=bill.is_demo,
        items=[
            SplitItemOut(
                id=item.id,
                name=item.name,
                quantity=item.quantity,
                price_cents=item.price_cents,
                participants=json.loads(item.participants_json or "[]"),
            )
            for item in items
        ],
        per_person_cents=per_person_cents,
        created_at=bill.created_at,
    )


def _group_out(db: Session, group: SplitGroup) -> SplitGroupOut:
    members = _members_of(group)
    bill_count = int(
        db.scalar(
            select(func.count())
            .select_from(SplitBill)
            .where(
                SplitBill.group_id == group.id,
                SplitBill.is_settled.is_(False),
            )
        )
        or 0
    )
    total_cents = int(
        db.scalar(
            select(func.coalesce(func.sum(SplitBill.total_cents), 0)).where(
                SplitBill.group_id == group.id,
                SplitBill.is_settled.is_(False),
            )
        )
        or 0
    )
    return SplitGroupOut(
        id=group.id,
        name=group.name,
        members=members,
        is_demo=group.is_demo,
        unsettled_bill_count=bill_count,
        unsettled_total_cents=total_cents,
        created_at=group.created_at,
    )


@router.post("/ocr", response_model=OcrResponse)
async def ocr_bill_image(
    file: UploadFile = File(...),
    mode: Literal["auto", "receipt", "takeout"] = Query(default="auto"),
    current_user: User = Depends(get_current_user),
) -> OcrResponse:
    """上传小票/外卖截图并返回结构化 OCR 结果。"""
    del current_user
    content = await file.read(MAX_IMAGE_BYTES + 1)
    if len(content) > MAX_IMAGE_BYTES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="图片大小超过 10MB 上限",
        )

    try:
        return await run_ocr_on_image(content, file.filename or "", mode)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc
    except TimeoutError as exc:
        raise HTTPException(
            status_code=status.HTTP_504_GATEWAY_TIMEOUT,
            detail="OCR 处理超时，请重试",
        ) from exc
    except (RuntimeError, OSError) as exc:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail=f"OCR 服务异常：{exc}",
        ) from exc


@router.get("/groups", response_model=list[SplitGroupOut])
def list_groups(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[SplitGroupOut]:
    """列出当前用户的全部分账组（含实时未结清统计）。"""
    groups = db.scalars(
        select(SplitGroup)
        .where(SplitGroup.user_id == current_user.id)
        .order_by(SplitGroup.id.desc())
    ).all()
    return [_group_out(db, group) for group in groups]


@router.post("/groups", response_model=SplitGroupOut, status_code=status.HTTP_201_CREATED)
def create_group(
    payload: SplitGroupCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SplitGroupOut:
    """创建分账组。"""
    group = SplitGroup(
        user_id=current_user.id,
        name=payload.name,
        members_json=json.dumps(payload.members, ensure_ascii=False),
        is_demo=False,
    )
    db.add(group)
    db.commit()
    db.refresh(group)
    return _group_out(db, group)


@router.delete("/groups/{group_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_group(
    group_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除分账组，依赖外键级联清理账单、明细与还款记录。"""
    group = _get_owned_group(db, group_id, current_user.id)
    db.delete(group)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/groups/{group_id}/bills", response_model=list[SplitBillOut])
def list_group_bills(
    group_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[SplitBillOut]:
    """列出分账组账单，附带服务端计算的每人分摊。"""
    group = _get_owned_group(db, group_id, current_user.id)
    members = _members_of(group)
    bills = db.scalars(
        select(SplitBill)
        .where(
            SplitBill.user_id == current_user.id,
            SplitBill.group_id == group.id,
        )
        .order_by(SplitBill.bill_date.desc(), SplitBill.id.desc())
    ).all()
    result: list[SplitBillOut] = []
    for bill in bills:
        items = list(
            db.scalars(
                select(SplitItem)
                .where(SplitItem.bill_id == bill.id)
                .order_by(SplitItem.id.asc())
            ).all()
        )
        result.append(_bill_out(bill, items, members))
    return result


@router.post(
    "/groups/{group_id}/bills",
    response_model=SplitBillOut,
    status_code=status.HTTP_201_CREATED,
)
def create_group_bill(
    group_id: int,
    payload: SplitBillCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SplitBillOut:
    """在分账组内新建账单并精确计算每人应付。"""
    group = _get_owned_group(db, group_id, current_user.id)
    members = _members_of(group)
    if payload.payer_name not in members:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="垫付人必须是分账组成员",
        )

    try:
        total_cents, _ = calculate_bill_shares(
            payload.items, payload.extra_fee_cents, members
        )
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc

    bill = SplitBill(
        user_id=current_user.id,
        group_id=group.id,
        title=payload.title,
        bill_date=payload.bill_date or datetime.now(timezone.utc).date(),
        payer_name=payload.payer_name,
        extra_fee_cents=payload.extra_fee_cents,
        total_cents=total_cents,
        is_settled=False,
        is_demo=False,
    )
    db.add(bill)
    db.flush()
    for item in payload.items:
        db.add(
            SplitItem(
                bill_id=bill.id,
                name=item.name,
                quantity=item.quantity,
                price_cents=item.price_cents,
                participants_json=json.dumps(
                    item.participants, ensure_ascii=False
                ),
            )
        )
    db.commit()
    db.refresh(bill)
    items = list(
        db.scalars(
            select(SplitItem)
            .where(SplitItem.bill_id == bill.id)
            .order_by(SplitItem.id.asc())
        ).all()
    )
    return _bill_out(bill, items, members)


@router.delete("/bills/{bill_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_bill(
    bill_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除分账单（级联清理其商品明细）。"""
    bill = _get_owned_bill(db, bill_id, current_user.id)
    db.delete(bill)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/groups/{group_id}/settlement", response_model=GroupSettlementOut)
def get_group_settlement(
    group_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> GroupSettlementOut:
    """实时计算整组净额与最少转账清账方案。"""
    group = _get_owned_group(db, group_id, current_user.id)
    return compute_group_settlement(db, current_user.id, group)


@router.post(
    "/groups/{group_id}/settlements",
    response_model=SplitSettlementOut,
    status_code=status.HTTP_201_CREATED,
)
def create_settlement(
    group_id: int,
    payload: SplitSettlementCreate,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SplitSettlementOut:
    """记录一笔成员之间的还款。"""
    group = _get_owned_group(db, group_id, current_user.id)
    members = _members_of(group)
    if payload.from_member not in members or payload.to_member not in members:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="还款双方必须都是分账组成员",
        )
    if payload.from_member == payload.to_member:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="还款双方不能是同一位成员",
        )

    settlement = SplitSettlement(
        user_id=current_user.id,
        group_id=group.id,
        from_member=payload.from_member,
        to_member=payload.to_member,
        amount_cents=payload.amount_cents,
        is_archived=False,
        settled_at=datetime.now(timezone.utc),
    )
    db.add(settlement)
    db.commit()
    db.refresh(settlement)
    return SplitSettlementOut(
        id=settlement.id,
        group_id=settlement.group_id,
        from_member=settlement.from_member,
        to_member=settlement.to_member,
        amount_cents=settlement.amount_cents,
        is_archived=settlement.is_archived,
        settled_at=settlement.settled_at,
    )


@router.delete("/settlements/{settlement_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_settlement(
    settlement_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """撤销一笔未归档的还款记录。"""
    settlement = _get_owned_settlement(db, settlement_id, current_user.id)
    if settlement.is_archived:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="已归档的还款记录不可撤销",
        )
    db.delete(settlement)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post(
    "/groups/{group_id}/settle-all",
    response_model=SettleAllResponse,
)
def settle_all(
    group_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> SettleAllResponse:
    """一键结清：账单置已结算、未归档还款置已归档。"""
    group = _get_owned_group(db, group_id, current_user.id)

    bills_result = db.execute(
        update(SplitBill)
        .where(
            SplitBill.user_id == current_user.id,
            SplitBill.group_id == group.id,
            SplitBill.is_settled.is_(False),
        )
        .values(is_settled=True)
        .execution_options(synchronize_session=False)
    )
    settlements_result = db.execute(
        update(SplitSettlement)
        .where(
            SplitSettlement.user_id == current_user.id,
            SplitSettlement.group_id == group.id,
            SplitSettlement.is_archived.is_(False),
        )
        .values(is_archived=True)
        .execution_options(synchronize_session=False)
    )
    db.commit()

    return SettleAllResponse(
        bills_settled=max(0, int(bills_result.rowcount or 0)),
        settlements_archived=max(0, int(settlements_result.rowcount or 0)),
    )
