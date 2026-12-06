"""分账相关路由（Task 5 先实现图片 OCR，Task 6 继续补充分账组/分账单）。"""

from __future__ import annotations

from typing import Literal

from fastapi import APIRouter, Depends, File, HTTPException, Query, UploadFile, status

from app.core.security import get_current_user
from app.db.models import User
from app.schemas.splits import OcrResponse
from app.services.ocr_service import run_ocr_on_image

MAX_IMAGE_BYTES = 10 * 1024 * 1024

router = APIRouter(prefix="/api/v1/splits", tags=["splits"])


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
