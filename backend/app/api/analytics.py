"""月度消费洞察路由：/api/v1/analytics/*。"""

from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import User
from app.schemas.analytics import MonthlyAnalyticsOut
from app.services.analytics_service import compute_monthly_analytics

router = APIRouter(prefix="/api/v1/analytics", tags=["analytics"])


@router.get("/monthly", response_model=MonthlyAnalyticsOut)
def monthly_analytics(
    month: str | None = Query(default=None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> MonthlyAnalyticsOut:
    """返回当前用户指定月份（默认当前 UTC 月）的消费洞察。"""
    year_month = month or datetime.now(timezone.utc).strftime("%Y-%m")
    return compute_monthly_analytics(db, current_user.id, year_month)
