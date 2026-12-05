"""演示数据路由：/api/v1/demo/*。"""

from __future__ import annotations

from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import User
from app.schemas.demo import DemoClearResponse, DemoLoadResponse
from app.services.demo_service import clear_demo_data, load_demo_data

router = APIRouter(prefix="/api/v1/demo", tags=["demo"])


@router.post("/load", response_model=DemoLoadResponse)
def load_demo_data_route(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> DemoLoadResponse:
    """为当前登录用户一键加载演示数据（幂等）。"""
    return load_demo_data(db, current_user.id)


@router.delete("/clear", response_model=DemoClearResponse)
def clear_demo_data_route(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> DemoClearResponse:
    """清除当前登录用户的演示数据，保留真实数据与预算。"""
    return clear_demo_data(db, current_user.id)
