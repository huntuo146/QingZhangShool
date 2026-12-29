"""AI 消费顾问路由：连接测试、月度分析、文件脱敏/分析、报告历史。"""

from __future__ import annotations

import json
import time
from datetime import date, datetime, timezone
from typing import Any, Literal

from fastapi import (
    APIRouter,
    Depends,
    File,
    Form,
    Header,
    HTTPException,
    Query,
    Response,
    UploadFile,
    status,
)
from sqlalchemy import func, or_, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.i18n import (
    DEFAULT_CURRENCY,
    DEFAULT_LOCALE,
    default_ai_report_title,
    get_currency_meta,
    resolve_default_currency,
    resolve_locale,
)
from app.core.security import get_current_user
from app.db.database import get_db
from app.db.models import AIReport, Transaction, User
from app.schemas.ai import (
    AIReportOut,
    AiAnalyzeRequest,
    AiModelsRequest,
    AiModelsResponse,
    AiPeriodAnalyzeRequest,
    AiReportRenameRequest,
    AiTestRequest,
    AiTestResponse,
    DesensitizedBillRowOut,
    FileDesensitizePreviewOut,
    QuickParseRequest,
    QuickParseResponse,
    RedactionStatsOut,
)
from app.services.ai_service import (
    _sanitize_secret,
    build_ai_context,
    build_ai_messages,
    build_offline_fallback_report,
    chat_completion,
    list_available_models,
    validate_ai_base_url,
    validate_ai_models_url,
)
from app.services.analytics_service import (
    compute_monthly_analytics,
    compute_period_analytics,
)
from app.services.bill_desensitizer import desensitize_bill_path
from app.services.ephemeral_upload import (
    MAX_BILL_UPLOAD_BYTES,
    BillFileTooLargeError,
    async_ephemeral_bill_upload,
)
from app.services.quick_parse_service import parse_quick_bills

MAX_FILE_BYTES = MAX_BILL_UPLOAD_BYTES

router = APIRouter(prefix="/api/v1/ai", tags=["ai"])


def _month_bounds(year_month: str) -> tuple[datetime, datetime]:
    year, month = (int(part) for part in year_month.split("-"))
    start = datetime(year, month, 1, tzinfo=timezone.utc)
    if month == 12:
        end = datetime(year + 1, 1, 1, tzinfo=timezone.utc)
    else:
        end = datetime(year, month + 1, 1, tzinfo=timezone.utc)
    return start, end


def _top_merchants(
    db: Session,
    user_id: int,
    year_month: str,
    *,
    default_currency: str = DEFAULT_CURRENCY,
) -> list[dict[str, Any]]:
    start, end = _month_bounds(year_month)
    rows = db.execute(
        select(
            Transaction.merchant,
            func.sum(Transaction.amount_cents).label("amount_cents"),
            func.count(Transaction.id).label("tx_count"),
        )
        .where(
            Transaction.user_id == user_id,
            Transaction.direction == "expense",
            Transaction.occurred_at >= start,
            Transaction.occurred_at < end,
            or_(
                Transaction.currency.is_(None),
                Transaction.currency == "",
                Transaction.currency == default_currency,
            ),
        )
        .group_by(Transaction.merchant)
        .order_by(func.sum(Transaction.amount_cents).desc())
        .limit(10)
    ).all()
    return [
        {
            "merchant": str(row.merchant),
            "amount_cents": int(row.amount_cents),
            "count": int(row.tx_count),
        }
        for row in rows
    ]


def _redaction_from_json(raw: str | None) -> RedactionStatsOut | None:
    if not raw:
        return None
    try:
        payload = json.loads(raw)
    except (TypeError, ValueError):
        return None
    if not isinstance(payload, dict):
        return None
    try:
        return RedactionStatsOut.model_validate(payload)
    except Exception:
        return None


def _default_report_title(
    year_month: str, *, locale: str = DEFAULT_LOCALE
) -> str:
    """按来源期间与语言生成默认报告标题。"""
    return default_ai_report_title(year_month, locale=locale)


def _report_out(report: AIReport) -> AIReportOut:
    try:
        summary = json.loads(report.summary_json or "{}")
    except (TypeError, ValueError):
        summary = {}
    if not isinstance(summary, dict):
        summary = {}
    return AIReportOut(
        id=report.id,
        year_month=report.year_month,
        title=(report.title or "").strip()
        or _default_report_title(report.year_month),
        source_type=report.source_type,
        model_name=report.model_name,
        persona=report.persona,
        desensitized=report.desensitized,
        redaction_stats=_redaction_from_json(report.redaction_stats_json),
        summary=summary,
        report_markdown=report.report_markdown,
        created_at=report.created_at,
    )


def _store_report(
    db: Session,
    *,
    user_id: int,
    year_month: str,
    source_type: str,
    model_name: str,
    persona: str,
    desensitized: bool,
    summary: dict[str, Any],
    report_markdown: str,
    redaction_stats: RedactionStatsOut | None = None,
    title: str | None = None,
) -> AIReport:
    report_title = (title or "").strip() or _default_report_title(year_month)
    report = AIReport(
        user_id=user_id,
        year_month=str(year_month)[:32],
        title=report_title[:128],
        source_type=source_type,
        model_name=str(model_name)[:128],
        persona=str(persona)[:32],
        desensitized=desensitized,
        redaction_stats_json=(
            json.dumps(redaction_stats.model_dump(), ensure_ascii=False)
            if redaction_stats is not None
            else None
        ),
        summary_json=json.dumps(summary, ensure_ascii=False, default=str),
        report_markdown=report_markdown,
    )
    db.add(report)
    db.commit()
    db.refresh(report)
    return report


def _build_period_context(
    period: Any, desensitized: bool
) -> dict[str, Any]:
    """构建周期复盘 AI 上下文；脱敏时剔除商户与商品描述。"""
    meta = get_currency_meta(getattr(period, "default_currency", DEFAULT_CURRENCY))
    context: dict[str, Any] = {
        "source_type": "period_db",
        "period_type": period.period_type,
        "period_label": period.period_label,
        "start_month": period.start_month,
        "end_month": period.end_month,
        "currency_code": meta.code,
        "currency_symbol": meta.symbol,
        "currency_decimals": meta.decimals,
        "total_expense_cents": period.total_expense_cents,
        "total_income_cents": period.total_income_cents,
        "net_balance_cents": period.net_balance_cents,
        "transaction_count": period.transaction_count,
        "monthly_series": [
            point.model_dump() for point in period.monthly_series
        ],
        "category_breakdown": [
            item.model_dump() for item in period.category_breakdown
        ],
        "latte_factor": period.latte_factor.model_dump(),
        "other_currency_totals": [
            item.model_dump()
            for item in (getattr(period, "other_currency_totals", None) or [])
        ],
        "most_expensive_day": (
            period.most_expensive_day.model_dump()
            if period.most_expensive_day is not None
            else None
        ),
    }
    if desensitized:
        context["max_expense_bill"] = (
            {
                "date": period.max_expense_bill.occurred_at.date().isoformat(),
                "category": period.max_expense_bill.category,
                "amount_cents": period.max_expense_bill.amount_cents,
            }
            if period.max_expense_bill is not None
            else None
        )
    else:
        context["top_merchants"] = [
            item.model_dump() for item in period.top_merchants
        ]
        context["max_expense_bill"] = (
            period.max_expense_bill.model_dump(mode="json")
            if period.max_expense_bill is not None
            else None
        )
    return context


@router.post("/test", response_model=AiTestResponse)
async def test_ai_connection(
    payload: AiTestRequest,
    current_user: User = Depends(get_current_user),
) -> AiTestResponse:
    """校验自定义 AI 地址并发起一次最小测试请求。"""
    del current_user
    api_key = payload.api_key.strip()
    model_name = payload.model_name.strip()
    if not api_key or not model_name:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="api_key 与 model_name 不能为空",
        )

    allow_private = get_settings().allow_private_ai_endpoints
    try:
        chat_url = validate_ai_base_url(payload.base_url, allow_private)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc

    started_at = time.perf_counter()
    try:
        _, latency_ms = await chat_completion(
            chat_url,
            api_key,
            model_name,
            [{"role": "user", "content": "请回复 OK"}],
            max_tokens=64,
            allow_reasoning_only=True,
            retry_on_empty=False,
        )
    except RuntimeError as exc:
        latency_ms = int(round((time.perf_counter() - started_at) * 1000))
        return AiTestResponse(
            ok=False,
            latency_ms=latency_ms,
            message=_sanitize_secret(str(exc), api_key),
        )

    return AiTestResponse(
        ok=True,
        latency_ms=latency_ms,
        message="连接成功",
    )


@router.post("/models", response_model=AiModelsResponse)
async def fetch_ai_models(
    payload: AiModelsRequest,
    current_user: User = Depends(get_current_user),
) -> AiModelsResponse:
    """校验自定义 AI 地址并从上游 /models 自动拉取可用模型列表。"""
    del current_user
    api_key = (payload.api_key or "").strip()
    allow_private = get_settings().allow_private_ai_endpoints
    try:
        models_url = validate_ai_models_url(payload.base_url, allow_private)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc

    try:
        models = await list_available_models(models_url, api_key)
    except RuntimeError as exc:
        return AiModelsResponse(
            ok=False,
            models=[],
            message=_sanitize_secret(str(exc), api_key),
        )

    if not models:
        return AiModelsResponse(
            ok=False,
            models=[],
            message="上游未返回可用模型，请手动填写模型 ID",
        )

    return AiModelsResponse(
        ok=True,
        models=models,
        message=f"已拉取 {len(models)} 个可用模型",
    )


@router.post("/analyze", response_model=AIReportOut)
async def analyze_month(
    payload: AiAnalyzeRequest,
    accept_language: str | None = Header(default=None, alias="Accept-Language"),
    x_default_currency: str | None = Header(default=None, alias="X-Default-Currency"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AIReportOut:
    """按月生成 AI 消费洞察并落库。"""
    locale = resolve_locale(accept_language)
    currency = resolve_default_currency(header_value=x_default_currency)
    year_month = payload.year_month or datetime.now(timezone.utc).strftime("%Y-%m")
    analytics = compute_monthly_analytics(
        db,
        current_user.id,
        year_month,
        default_currency=currency,
        locale=locale,
    )
    top_merchants = (
        []
        if payload.desensitized
        else _top_merchants(
            db, current_user.id, year_month, default_currency=currency
        )
    )
    context = build_ai_context(
        analytics, top_merchants, payload.desensitized, currency_code=currency
    )

    api_key = (payload.api_key or "").strip()
    custom_prompt = _sanitize_secret(
        (payload.custom_persona_prompt or "").strip()[:500], api_key
    )
    if payload.use_offline_fallback:
        model_name = "offline-rule-engine"
        report_markdown = build_offline_fallback_report(
            context,
            payload.persona,
            "monthly_db",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        report_markdown = _sanitize_secret(report_markdown, api_key)
    else:
        base_url = (payload.base_url or "").strip()
        model_input = (payload.model_name or "").strip()
        chat_url = ""
        if base_url:
            try:
                chat_url = validate_ai_base_url(
                    base_url,
                    get_settings().allow_private_ai_endpoints,
                )
            except ValueError as exc:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=str(exc),
                ) from exc
        if not chat_url or not api_key or not model_input:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="在线 AI 分析需要提供 base_url、api_key 与 model_name",
            )

        messages = build_ai_messages(
            context,
            payload.persona,
            "monthly_db",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        try:
            content, _ = await chat_completion(
                chat_url,
                api_key,
                model_input,
                messages,
                max_tokens=payload.max_tokens,
                temperature=payload.temperature,
                enable_thinking=payload.enable_thinking,
                reasoning_effort=payload.reasoning_effort,
            )
        except RuntimeError as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=_sanitize_secret(str(exc), api_key),
            ) from exc
        report_markdown = _sanitize_secret(content, api_key).strip()
        if not report_markdown:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail="AI 模型本次未返回正文内容，请点击重试或切换标准对话模型",
            )
        model_name = _sanitize_secret(model_input, api_key)

    stored = _store_report(
        db,
        user_id=current_user.id,
        year_month=year_month,
        title=_default_report_title(year_month, locale=locale),
        source_type="monthly_db",
        model_name=model_name,
        persona=payload.persona,
        desensitized=payload.desensitized,
        summary=context,
        report_markdown=report_markdown,
        redaction_stats=None,
    )
    return _report_out(stored)


@router.post("/analyze-period", response_model=AIReportOut)
async def analyze_period(
    payload: AiPeriodAnalyzeRequest,
    accept_language: str | None = Header(default=None, alias="Accept-Language"),
    x_default_currency: str | None = Header(default=None, alias="X-Default-Currency"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AIReportOut:
    """按年度 / 学期生成 AI 消费复盘并落库，无 Key 时自动离线简报。"""
    locale = resolve_locale(accept_language)
    currency = resolve_default_currency(header_value=x_default_currency)
    period = compute_period_analytics(
        db,
        current_user.id,
        payload.period_type,
        payload.year,
        payload.semester,
        default_currency=currency,
        locale=locale,
    )
    context = _build_period_context(period, payload.desensitized)

    api_key = (payload.api_key or "").strip()
    custom_prompt = _sanitize_secret(
        (payload.custom_persona_prompt or "").strip()[:500], api_key
    )
    if payload.use_offline_fallback or not api_key:
        model_name = "offline-rule-engine"
        report_markdown = build_offline_fallback_report(
            context,
            payload.persona,
            "period_db",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        report_markdown = _sanitize_secret(report_markdown, api_key)
    else:
        base_url = (payload.base_url or "").strip()
        model_input = (payload.model_name or "").strip()
        if not base_url or not model_input:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="在线 AI 分析需要提供 base_url、api_key 与 model_name",
            )
        try:
            chat_url = validate_ai_base_url(
                base_url,
                get_settings().allow_private_ai_endpoints,
            )
        except ValueError as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=str(exc),
            ) from exc

        messages = build_ai_messages(
            context,
            payload.persona,
            "period_db",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        try:
            content, _ = await chat_completion(
                chat_url,
                api_key,
                model_input,
                messages,
                max_tokens=payload.max_tokens,
                temperature=payload.temperature,
                enable_thinking=payload.enable_thinking,
                reasoning_effort=payload.reasoning_effort,
            )
        except RuntimeError as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=_sanitize_secret(str(exc), api_key),
            ) from exc
        report_markdown = _sanitize_secret(content, api_key).strip()
        if not report_markdown:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail="AI 模型本次未返回正文内容，请点击重试或切换标准对话模型",
            )
        model_name = _sanitize_secret(model_input, api_key)

    stored = _store_report(
        db,
        user_id=current_user.id,
        year_month=period.period_label,
        title=_default_report_title(period.period_label, locale=locale),
        source_type="period_db",
        model_name=model_name,
        persona=payload.persona,
        desensitized=payload.desensitized,
        summary=context,
        report_markdown=report_markdown,
        redaction_stats=None,
    )
    return _report_out(stored)


@router.post("/quick-parse", response_model=QuickParseResponse)
async def quick_parse(
    payload: QuickParseRequest,
    current_user: User = Depends(get_current_user),
) -> QuickParseResponse:
    """一句话速记：AI 解析优先，无 Key 或失败时回退本地中文规则解析。"""
    del current_user
    reference = (
        date.fromisoformat(payload.reference_date)
        if payload.reference_date
        else None
    )
    try:
        return await parse_quick_bills(
            payload.text,
            reference,
            base_url=payload.base_url,
            api_key=payload.api_key,
            model_name=payload.model_name,
            allow_private=get_settings().allow_private_ai_endpoints,
        )
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=_sanitize_secret(str(exc), payload.api_key),
        ) from exc


@router.post("/desensitize-file", response_model=FileDesensitizePreviewOut)
async def preview_desensitized_file(
    file: UploadFile = File(...),
    current_user: User = Depends(get_current_user),
) -> FileDesensitizePreviewOut:
    """上传账单导出文件（最大 50MB）并返回强脱敏预览，解析后立即销毁原始临时文件。"""
    del current_user
    try:
        async with async_ephemeral_bill_upload(
            file, max_bytes=MAX_FILE_BYTES
        ) as temp_path:
            bundle = desensitize_bill_path(file.filename or "", temp_path)
    except (BillFileTooLargeError, ValueError) as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc

    return FileDesensitizePreviewOut(
        detected_source=bundle.detected_source,
        date_range=bundle.date_range,
        total_rows=bundle.total_rows,
        skipped_count=bundle.skipped_count,
        summary_stats=bundle.summary_stats,
        redaction_stats=bundle.redaction_stats,
        preview_rows=bundle.preview_rows,
    )


@router.post("/analyze-file", response_model=AIReportOut)
async def analyze_exported_file(
    file: UploadFile = File(...),
    persona: Literal["gentle", "rational", "roast", "custom"] = Form(default="rational"),
    custom_persona_prompt: str | None = Form(default=None),
    use_offline_fallback: bool = Form(default=False),
    base_url: str | None = Form(default=None),
    api_key: str | None = Form(default=None),
    model_name: str | None = Form(default=None),
    enable_thinking: bool = Form(default=True),
    reasoning_effort: Literal["low", "medium", "high", "max"] = Form(default="medium"),
    max_tokens: int = Form(default=8192, ge=512, le=65536),
    temperature: float = Form(default=0.7, ge=0.0, le=2.0),
    accept_language: str | None = Header(default=None, alias="Accept-Language"),
    x_default_currency: str | None = Header(default=None, alias="X-Default-Currency"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AIReportOut:
    """对导出的账单文件（最大 50MB）做强脱敏后调用 AI 分析并落库，解析完成后即焚原文件。"""
    locale = resolve_locale(accept_language)
    currency = resolve_default_currency(header_value=x_default_currency)
    meta = get_currency_meta(currency)
    try:
        async with async_ephemeral_bill_upload(
            file, max_bytes=MAX_FILE_BYTES
        ) as temp_path:
            bundle = desensitize_bill_path(file.filename or "", temp_path)
    except (BillFileTooLargeError, ValueError) as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(exc),
        ) from exc

    context: dict[str, Any] = {
        "source_type": "exported_file",
        "detected_source": bundle.detected_source,
        "date_range": bundle.date_range,
        "total_rows": bundle.total_rows,
        "skipped_count": bundle.skipped_count,
        "currency_code": meta.code,
        "currency_symbol": meta.symbol,
        "currency_decimals": meta.decimals,
        "summary_stats": bundle.summary_stats,
        "sample_rows": [
            row.model_dump() for row in bundle.sample_rows
        ],
    }

    key = (api_key or "").strip()
    custom_prompt = _sanitize_secret(
        (custom_persona_prompt or "").strip()[:500], key
    )
    if use_offline_fallback:
        model_name_value = "offline-rule-engine"
        report_summary = dict(bundle.summary_stats)
        report_summary["date_range"] = bundle.date_range
        report_summary["total_rows"] = bundle.total_rows
        report_markdown = build_offline_fallback_report(
            report_summary,
            persona,
            "exported_file",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        report_markdown = _sanitize_secret(report_markdown, key)
    else:
        base = (base_url or "").strip()
        model_input = (model_name or "").strip()
        chat_url = ""
        if base:
            try:
                chat_url = validate_ai_base_url(
                    base,
                    get_settings().allow_private_ai_endpoints,
                )
            except ValueError as exc:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=str(exc),
                ) from exc
        if not chat_url or not key or not model_input:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="在线 AI 分析需要提供 base_url、api_key 与 model_name",
            )

        messages = build_ai_messages(
            context,
            persona,
            "exported_file",
            custom_prompt,
            locale=locale,
            currency_code=currency,
        )
        try:
            content_text, _ = await chat_completion(
                chat_url,
                key,
                model_input,
                messages,
                max_tokens=max_tokens,
                temperature=temperature,
                enable_thinking=enable_thinking,
                reasoning_effort=reasoning_effort,
            )
        except RuntimeError as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=_sanitize_secret(str(exc), key),
            ) from exc
        report_markdown = _sanitize_secret(content_text, key).strip()
        if not report_markdown:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail="AI 模型本次未返回正文内容，请点击重试或切换标准对话模型",
            )
        model_name_value = _sanitize_secret(model_input, key)

    stored = _store_report(
        db,
        user_id=current_user.id,
        year_month=bundle.date_range[:32],
        title=(
            f"{bundle.date_range[:32]} 账单分析"
            if locale == DEFAULT_LOCALE
            else _default_report_title(bundle.date_range[:32], locale=locale)
        ),
        source_type="exported_file",
        model_name=model_name_value,
        persona=persona,
        desensitized=True,
        summary=context,
        report_markdown=report_markdown,
        redaction_stats=bundle.redaction_stats,
    )
    return _report_out(stored)


@router.get("/reports", response_model=list[AIReportOut])
def list_ai_reports(
    limit: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[AIReportOut]:
    """按时间倒序返回当前用户的 AI 报告。"""
    reports = db.scalars(
        select(AIReport)
        .where(AIReport.user_id == current_user.id)
        .order_by(
            AIReport.created_at.desc(),
            AIReport.id.desc(),
        )
        .limit(limit)
    ).all()
    return [_report_out(report) for report in reports]


def _get_owned_report(db: Session, report_id: int, user_id: int) -> AIReport:
    """取出属于当前用户的报告，不存在或越权统一 404。"""
    report = db.scalar(
        select(AIReport).where(
            AIReport.id == report_id,
            AIReport.user_id == user_id,
        )
    )
    if report is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="AI 报告不存在",
        )
    return report


@router.patch("/reports/{report_id}", response_model=AIReportOut)
def rename_ai_report(
    report_id: int,
    payload: AiReportRenameRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AIReportOut:
    """重命名当前用户的 AI 报告。"""
    report = _get_owned_report(db, report_id, current_user.id)
    report.title = payload.title.strip()[:128]
    db.commit()
    db.refresh(report)
    return _report_out(report)


@router.delete("/reports/{report_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_ai_report(
    report_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """删除当前用户的 AI 报告。"""
    report = _get_owned_report(db, report_id, current_user.id)
    db.delete(report)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
