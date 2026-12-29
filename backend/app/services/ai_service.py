"""AI 消费顾问编排：SSRF 校验、OpenAI 兼容调用、上下文与离线简报。"""

from __future__ import annotations

import ipaddress
import json
import re
import socket
import time
from typing import Any
from urllib.parse import urlsplit, urlunsplit

import httpx

from app.core.i18n import (
    DEFAULT_CURRENCY,
    DEFAULT_LOCALE,
    ai_language_directive,
    format_money,
    get_currency_meta,
    resolve_default_currency,
    resolve_locale,
)
from app.schemas.analytics import MonthlyAnalyticsOut

_REQUEST_TIMEOUT_SECONDS = 120.0
_DEFAULT_MAX_TOKENS = 8192
_VALID_REASONING_EFFORTS = {"low", "medium", "high", "max"}
_THINK_BLOCK_RE = re.compile(r"<think>.*?</think>", re.IGNORECASE | re.DOTALL)

_PERSONA_INSTRUCTIONS = {
    "gentle": "语气温和、鼓励，先肯定用户，再提出小步改进建议。",
    "rational": "语气客观、理性，用数据说话，避免情绪化表达。",
    "roast": "语气毒舌、幽默但真诚，指出浪费但不做人身攻击。",
}

_REQUIRED_HEADINGS = (
    "## 消费画像一句话总结",
    "## 本月亮点与消费隐患",
    "## 下周可执行省钱行动清单",
)

_LOCALIZED_HEADINGS: dict[str, tuple[str, str, str]] = {
    "zh-CN": _REQUIRED_HEADINGS,
    "zh-HK": (
        "## 消費畫像一句話總結",
        "## 本月亮點與消費隱患",
        "## 下週可執行慳錢行動清單",
    ),
    "zh-MO": (
        "## 消費畫像一句話總結",
        "## 本月亮點與消費隱患",
        "## 下週可執行慳錢行動清單",
    ),
    "zh-TW": (
        "## 消費畫像一句話總結",
        "## 本月亮點與消費隱患",
        "## 下週可執行省錢行動清單",
    ),
    "en": (
        "## One-Line Spending Profile",
        "## Highlights & Spending Risks",
        "## Actionable Saving Plan for Next Week",
    ),
    "ja": (
        "## 今月の消費傾向まとめ",
        "## 良い点と使いすぎの注意点",
        "## 来週から実践できる節約アクション",
    ),
    "es": (
        "## Resumen de tu perfil de gasto",
        "## Puntos clave y alertas de consumo",
        "## Plan de ahorro práctico para la próxima semana",
    ),
    "de": (
        "## Kurzprofil deiner Ausgaben",
        "## Highlights & Ausgabenrisiken",
        "## Konkrete Spartipps für nächste Woche",
    ),
}


def _format_yuan(cents: int) -> str:
    """纯整数分格式化，避免浮点金额误差。"""
    sign = "-" if cents < 0 else ""
    value = abs(int(cents))
    return f"{sign}{value // 100}.{value % 100:02d}"


def _sanitize_secret(text: str, api_key: str | None) -> str:
    """把所有对外文本中的 API Key 原文替换为 ***。"""
    message = str(text or "")
    key = (api_key or "").strip()
    if key:
        message = message.replace(key, "***")
    return message


def _is_blocked_ip(address: str) -> bool:
    try:
        ip = ipaddress.ip_address(address.split("%")[0])
    except ValueError:
        return True
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return (
        ip.is_loopback
        or ip.is_private
        or ip.is_link_local
        or ip.is_reserved
        or ip.is_multicast
        or ip.is_unspecified
    )


def _validate_ai_url_parts(base_url: str, allow_private: bool):
    """校验 AI 接口地址的协议、凭据、端口与解析后的全部 IP。"""
    candidate = (base_url or "").strip()
    if not candidate:
        raise ValueError("AI 接口地址不能为空")
    try:
        parts = urlsplit(candidate)
    except ValueError as exc:
        raise ValueError("AI 接口地址格式非法") from exc

    if parts.scheme not in {"http", "https"}:
        raise ValueError("AI 接口地址仅支持 http 或 https 协议")
    if not parts.hostname:
        raise ValueError("AI 接口地址缺少有效主机名")
    if parts.username is not None or parts.password is not None:
        raise ValueError("AI 接口地址不允许包含账号密码凭据")
    try:
        port = parts.port
    except ValueError as exc:
        raise ValueError("AI 接口地址端口非法") from exc
    if port is None:
        port = 443 if parts.scheme == "https" else 80
    if not 1 <= port <= 65535:
        raise ValueError("AI 接口地址端口非法")

    hostname = parts.hostname
    addresses: set[str] = set()
    try:
        literal = ipaddress.ip_address(hostname.split("%")[0])
    except ValueError:
        literal = None
    if literal is not None:
        addresses.add(str(literal))
    else:
        try:
            infos = socket.getaddrinfo(
                hostname, port, type=socket.SOCK_STREAM
            )
        except OSError as exc:
            raise ValueError("AI 接口域名解析失败") from exc
        for info in infos:
            if info[4]:
                addresses.add(str(info[4][0]))
        if not addresses:
            raise ValueError("AI 接口域名解析失败")

    if not allow_private:
        for address in addresses:
            if _is_blocked_ip(address):
                raise ValueError(
                    "安全策略禁止访问本机、内网或云元数据地址"
                )
    return parts


def validate_ai_base_url(base_url: str, allow_private: bool) -> str:
    """校验 AI 接口地址并返回补全 /chat/completions 的地址。"""
    parts = _validate_ai_url_parts(base_url, allow_private)
    path = (parts.path or "").rstrip("/")
    if not path.endswith("/chat/completions"):
        path = f"{path}/chat/completions"
    return urlunsplit(
        (parts.scheme, parts.netloc, path, parts.query, "")
    )


def validate_ai_models_url(base_url: str, allow_private: bool) -> str:
    """校验 AI 接口地址并返回补全 /models 的地址。"""
    parts = _validate_ai_url_parts(base_url, allow_private)
    path = (parts.path or "").rstrip("/")
    if path.endswith("/chat/completions"):
        path = path[: -len("/chat/completions")]
    if not path.endswith("/models"):
        path = f"{path}/models"
    return urlunsplit(
        (parts.scheme, parts.netloc, path, parts.query, "")
    )


async def list_available_models(
    models_url: str,
    api_key: str,
    limit: int = 200,
) -> list[str]:
    """向 OpenAI 兼容 /models 接口拉取可用模型 ID 列表。"""
    headers: dict[str, str] = {"Accept": "application/json"}
    key = (api_key or "").strip()
    if key:
        headers["Authorization"] = f"Bearer {key}"

    try:
        async with httpx.AsyncClient(
            timeout=20.0,
            follow_redirects=False,
        ) as client:
            response = await client.get(models_url, headers=headers)
    except httpx.TimeoutException:
        raise RuntimeError("拉取模型列表超时，请检查网络或稍后重试") from None
    except httpx.HTTPError as exc:
        raise RuntimeError(
            _sanitize_secret(f"模型接口连接失败：{exc}", key)
        ) from None
    except Exception as exc:
        raise RuntimeError(
            _sanitize_secret(f"拉取模型列表异常：{exc}", key)
        ) from None

    if response.status_code in (401, 403):
        raise RuntimeError("API Key 无效或无权访问模型列表")
    if response.status_code == 404:
        raise RuntimeError("该服务商不支持 /models 自动拉取，请手动填写模型 ID")
    if response.status_code == 429:
        raise RuntimeError("请求过于频繁或余额不足")
    if response.status_code >= 400:
        raise RuntimeError(
            _sanitize_secret(
                f"上游模型列表返回错误（HTTP {response.status_code}）",
                key,
            )
        )

    try:
        data = response.json()
    except Exception:
        raise RuntimeError("上游模型列表响应格式异常") from None

    raw_items: Any = None
    if isinstance(data, dict):
        raw_items = data.get("data")
        if raw_items is None and isinstance(data.get("models"), list):
            raw_items = data.get("models")
    elif isinstance(data, list):
        raw_items = data

    if not isinstance(raw_items, list):
        raise RuntimeError("上游响应缺少模型列表字段")

    seen: set[str] = set()
    models: list[str] = []
    for item in raw_items:
        model_id = ""
        if isinstance(item, dict):
            model_id = str(item.get("id") or item.get("name") or "").strip()
        elif isinstance(item, str):
            model_id = item.strip()
        if model_id and model_id not in seen:
            seen.add(model_id)
            models.append(_sanitize_secret(model_id, key))

    models.sort(key=lambda m: m.lower())
    return models[:limit]


def _extract_text_parts(raw_content: Any) -> str:
    """兼容字符串与 OpenAI 多段 content 列表（跳过纯思考段）。"""
    if isinstance(raw_content, str):
        return raw_content
    if isinstance(raw_content, list):
        parts: list[str] = []
        for item in raw_content:
            if isinstance(item, str):
                parts.append(item)
            elif isinstance(item, dict):
                item_type = str(item.get("type") or "").lower()
                if item_type in {"thinking", "reasoning", "thought"}:
                    continue
                text_val = item.get("text")
                if isinstance(text_val, str) and text_val:
                    parts.append(text_val)
        return "".join(parts)
    return ""


def _clean_model_output(raw_text: str) -> str:
    """剥离部分推理模型混入正文中的 <think>...</think> 思考段。"""
    text = (raw_text or "").strip()
    if not text:
        return ""
    stripped = _THINK_BLOCK_RE.sub("", text).strip()
    if stripped:
        # 处理未闭合的截断 <think>：只保留标签前的有效正文
        lower = stripped.lower()
        open_idx = lower.find("<think>")
        if open_idx >= 0:
            return stripped[:open_idx].strip()
        return stripped
    return ""


def _extract_choice_payload(data: Any) -> tuple[str, str, str]:
    """提取 (清洗后正文, 推理文本, finish_reason)，兼容常见 OpenAI 网关变体。"""
    if not isinstance(data, dict):
        raise RuntimeError("上游模型响应格式异常")
    choices = data.get("choices")
    if not isinstance(choices, list) or not choices:
        raise RuntimeError("上游模型响应缺少内容")
    first = choices[0]
    if not isinstance(first, dict):
        raise RuntimeError("上游模型响应缺少内容")

    finish_reason = str(first.get("finish_reason") or "").strip().lower()
    message = first.get("message")
    raw_content = ""
    raw_reasoning = ""
    if isinstance(message, dict):
        raw_content = _extract_text_parts(message.get("content"))
        raw_reasoning = _extract_text_parts(
            message.get("reasoning_content") or message.get("reasoning")
        )
    if not raw_content and isinstance(first.get("text"), str):
        raw_content = first["text"]

    cleaned_content = _clean_model_output(raw_content)
    return cleaned_content, raw_reasoning.strip(), finish_reason


def _uses_enable_thinking_flag(chat_url: str, model_name: str) -> bool:
    """判断上游是否为优先采用 enable_thinking 布尔字段的国内常见网关/模型家族。"""
    u = (chat_url or "").lower()
    m = (model_name or "").lower()
    return (
        "dashscope" in u
        or "siliconflow" in u
        or "bigmodel" in u
        or "volces" in u
        or "qwen" in m
    )


def _build_payload_candidates(
    *,
    chat_url: str,
    model_name: str,
    messages: list[dict[str, Any]],
    max_tokens: int,
    temperature: float,
    enable_thinking: bool,
    reasoning_effort: str,
    include_reasoning_controls: bool,
) -> list[dict[str, Any]]:
    """构造按优先级排列的请求体候选列表，遇到上游 HTTP 400/422 自动逐级兼容降级。"""
    safe_tokens = max(16, min(int(max_tokens), 65536))
    safe_temp = round(max(0.0, min(float(temperature), 2.0)), 2)
    effort = reasoning_effort if reasoning_effort in _VALID_REASONING_EFFORTS else "medium"
    use_flag = _uses_enable_thinking_flag(chat_url, model_name)

    base: dict[str, Any] = {
        "model": model_name,
        "messages": messages,
        "max_tokens": safe_tokens,
        "temperature": safe_temp,
    }

    candidates: list[dict[str, Any]] = []
    if include_reasoning_controls:
        primary = dict(base)
        if use_flag:
            primary["enable_thinking"] = bool(enable_thinking)
            if enable_thinking:
                primary["reasoning_effort"] = effort
        else:
            primary["reasoning_effort"] = effort if enable_thinking else "none"
        candidates.append(primary)

        # 若上游只认标准 OpenAI low/medium/high（不认 max），先降级为 high
        if enable_thinking and effort == "max":
            downgraded = dict(base)
            if use_flag:
                downgraded["enable_thinking"] = True
                downgraded["reasoning_effort"] = "high"
            else:
                downgraded["reasoning_effort"] = "high"
            candidates.append(downgraded)

        # 若国内网关认 enable_thinking 但不认 reasoning_effort，仅保留 enable_thinking
        if use_flag and enable_thinking:
            flag_only = dict(base)
            flag_only["enable_thinking"] = True
            candidates.append(flag_only)

    # 通用标准 OpenAI 兜底（剥离思考扩展字段）
    candidates.append(dict(base))

    # 极端推理模型兜底（如 o1/o3 等禁止传 temperature，或老模型限制 max_tokens）
    minimal: dict[str, Any] = {
        "model": model_name,
        "messages": messages,
        "max_tokens": min(safe_tokens, 8192) if safe_tokens > 8192 else safe_tokens,
    }
    candidates.append(minimal)

    # 去重保序
    deduped: list[dict[str, Any]] = []
    seen_keys: set[str] = set()
    for item in candidates:
        sig = json.dumps(
            {k: v for k, v in item.items() if k != "messages"},
            sort_keys=True,
            ensure_ascii=False,
        )
        if sig not in seen_keys:
            seen_keys.add(sig)
            deduped.append(item)
    return deduped


async def _post_chat_once(
    chat_url: str,
    api_key: str,
    model_name: str,
    messages: list[dict[str, Any]],
    max_tokens: int,
    temperature: float,
    enable_thinking: bool = True,
    reasoning_effort: str = "medium",
    include_reasoning_controls: bool = True,
) -> tuple[str, str, str, int]:
    """执行单次 OpenAI 兼容请求，对上游不识别的新参数（HTTP 400/422）自动平滑降级。"""
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    candidates = _build_payload_candidates(
        chat_url=chat_url,
        model_name=model_name,
        messages=messages,
        max_tokens=max_tokens,
        temperature=temperature,
        enable_thinking=enable_thinking,
        reasoning_effort=reasoning_effort,
        include_reasoning_controls=include_reasoning_controls,
    )

    start = time.perf_counter()
    response: httpx.Response | None = None
    try:
        async with httpx.AsyncClient(
            timeout=_REQUEST_TIMEOUT_SECONDS,
            follow_redirects=False,
        ) as client:
            for idx, payload in enumerate(candidates):
                response = await client.post(
                    chat_url, headers=headers, json=payload
                )
                # 若命中参数不兼容 400/422 且还有更保守的降级候选，自动尝试下一个候选
                if response.status_code in (400, 422) and idx < len(candidates) - 1:
                    continue
                break
    except httpx.TimeoutException:
        raise RuntimeError(
            "AI 接口请求超时，可适当调低思考强度或稍后重试"
        ) from None
    except httpx.HTTPError as exc:
        raise RuntimeError(
            _sanitize_secret(f"AI 接口连接失败：{exc}", api_key)
        ) from None
    except Exception as exc:
        raise RuntimeError(
            _sanitize_secret(f"AI 接口调用异常：{exc}", api_key)
        ) from None

    assert response is not None
    latency_ms = int(round((time.perf_counter() - start) * 1000))
    if response.status_code in (401, 403):
        raise RuntimeError("API Key 无效或无权限")
    if response.status_code == 404:
        raise RuntimeError("模型名称或接口路径不存在")
    if response.status_code == 429:
        raise RuntimeError("请求过于频繁或余额不足")
    if response.status_code >= 400:
        raise RuntimeError(
            _sanitize_secret(
                f"上游模型返回错误（HTTP {response.status_code}）",
                api_key,
            )
        )

    try:
        data = response.json()
    except Exception:
        raise RuntimeError("上游模型响应格式异常") from None

    content, reasoning, finish_reason = _extract_choice_payload(data)
    return content, reasoning, finish_reason, latency_ms


async def chat_completion(
    chat_url: str,
    api_key: str,
    model_name: str,
    messages: list[dict[str, Any]],
    max_tokens: int = _DEFAULT_MAX_TOKENS,
    temperature: float = 0.7,
    enable_thinking: bool = True,
    reasoning_effort: str = "medium",
    allow_reasoning_only: bool = False,
    retry_on_empty: bool = True,
) -> tuple[str, int]:
    """向 OpenAI 兼容接口发起异步请求，返回 (非空内容, 延迟毫秒)。

    支持自定义思考开关、思考强度（low/medium/high/max）、最大输出长度与采样温度：
    1) 默认允许思考且默认 max_tokens=8192，避免思考与正文共用预算导致截断；
    2) 不支持 reasoning_effort/enable_thinking/temperature 的上游在 400/422 时自动降级；
    3) 首次返回空正文时自动扩容重试 1 次；若仍触及 length 上限则追加温和提醒。
    """
    safe_tokens = max(16, min(int(max_tokens), 65536))
    content, reasoning, finish_reason, latency_ms = await _post_chat_once(
        chat_url=chat_url,
        api_key=api_key,
        model_name=model_name,
        messages=messages,
        max_tokens=safe_tokens,
        temperature=temperature,
        enable_thinking=enable_thinking,
        reasoning_effort=reasoning_effort,
        include_reasoning_controls=not allow_reasoning_only,
    )
    if content:
        if finish_reason == "length" and not allow_reasoning_only:
            content = (
                f"{content}\n\n"
                f"> 提示：本次输出已触及当前最大长度上限（{safe_tokens} tokens），"
                "可在「设置 → AI 消费顾问 → 生成参数与思考模式」中调高 Max Tokens 或适当调低思考强度后重新生成。"
            )
        return _sanitize_secret(content, api_key), latency_ms
    if allow_reasoning_only and reasoning:
        return "OK", latency_ms

    if retry_on_empty and not allow_reasoning_only:
        retry_tokens = min(max(safe_tokens * 2, 8192), 32768)
        retry_messages = list(messages)
        if finish_reason == "length" or reasoning:
            retry_messages.append(
                {
                    "role": "user",
                    "content": "请直接输出简洁完整的三段式 Markdown 消费分析正文，避免在思考过程耗尽长度。",
                }
            )
        retry_content, retry_reasoning, retry_finish, retry_latency = await _post_chat_once(
            chat_url=chat_url,
            api_key=api_key,
            model_name=model_name,
            messages=retry_messages,
            max_tokens=retry_tokens,
            temperature=min(float(temperature), 0.6),
            enable_thinking=enable_thinking,
            reasoning_effort="low" if (enable_thinking and reasoning_effort in {"high", "max"}) else reasoning_effort,
            include_reasoning_controls=True,
        )
        total_latency = latency_ms + retry_latency
        if retry_content:
            if retry_finish == "length":
                retry_content = (
                    f"{retry_content}\n\n"
                    f"> 提示：本次输出已触及最大长度上限（{retry_tokens} tokens），"
                    "可在「设置 → 生成参数与思考模式」中继续调高 Max Tokens 后重新生成。"
                )
            return _sanitize_secret(retry_content, api_key), total_latency
        if retry_reasoning or reasoning:
            raise RuntimeError(
                "上游推理模型思考过程过长导致未输出正文，请在「设置 → 生成参数与思考模式」中调高 Max Tokens、调低思考强度或关闭思考模式后重试"
            )
        raise RuntimeError("上游模型本次返回空内容，请稍后重试或切换模型")

    if reasoning:
        raise RuntimeError(
            "上游推理模型思考过程过长导致未输出正文，请调高 Max Tokens 或调低思考强度后重试"
        )
    raise RuntimeError("上游模型本次返回空内容，请稍后重试")


def build_ai_context(
    analytics: MonthlyAnalyticsOut,
    top_merchants: list[dict[str, Any]],
    desensitized: bool,
    *,
    currency_code: str | None = None,
) -> dict[str, Any]:
    """构建月度 AI 上下文；脱敏时彻底剔除商户与商品描述。"""
    resolved_currency = resolve_default_currency(
        explicit=currency_code or analytics.default_currency
    )
    meta = get_currency_meta(resolved_currency)
    context: dict[str, Any] = {
        "year_month": analytics.year_month,
        "currency_code": meta.code,
        "currency_symbol": meta.symbol,
        "currency_decimals": meta.decimals,
        "total_expense_cents": analytics.total_expense_cents,
        "total_income_cents": analytics.total_income_cents,
        "net_balance_cents": analytics.net_balance_cents,
        "budget_limit_cents": analytics.budget_limit_cents,
        "budget_used_ratio": analytics.budget_used_ratio,
        "budget_status": analytics.budget_status,
        "mom_expense_delta_ratio": analytics.mom_expense_delta_ratio,
        "category_breakdown": [
            item.model_dump() for item in analytics.category_breakdown
        ],
        "daily_trend": [
            point.model_dump() for point in analytics.daily_trend
        ],
        "latte_factor": analytics.latte_factor.model_dump(),
        "other_currency_totals": [
            item.model_dump() for item in analytics.other_currency_totals
        ],
    }

    if desensitized:
        context["anomalies"] = [
            {
                "date": item.occurred_at.date().isoformat(),
                "category": item.category,
                "amount_cents": item.amount_cents,
                "amount_yuan": round(item.amount_cents / 100, 2),
                "amount_formatted": format_money(item.amount_cents, meta.code),
                "reason": item.reason,
            }
            for item in analytics.anomalies
        ]
    else:
        context["top_merchants"] = top_merchants
        context["anomalies"] = [
            {
                "date": item.occurred_at.date().isoformat(),
                "occurred_at": item.occurred_at.isoformat(),
                "merchant": item.merchant,
                "item_desc": item.item_desc,
                "category": item.category,
                "amount_cents": item.amount_cents,
                "amount_yuan": round(item.amount_cents / 100, 2),
                "amount_formatted": format_money(item.amount_cents, meta.code),
                "reason": item.reason,
            }
            for item in analytics.anomalies
        ]
    return context


def build_ai_messages(
    context: dict[str, Any],
    persona: str,
    source_type: str,
    custom_persona_prompt: str | None = None,
    *,
    locale: str = DEFAULT_LOCALE,
    currency_code: str = DEFAULT_CURRENCY,
) -> list[dict[str, str]]:
    """构造带固定三段式标题、语种约束与货币定标约束的 Prompt。"""
    resolved_locale = resolve_locale(locale)
    meta = get_currency_meta(
        currency_code or str(context.get("currency_code") or DEFAULT_CURRENCY)
    )
    clean_custom = (custom_persona_prompt or "").strip()[:500]
    if persona == "custom" and clean_custom:
        persona_instruction = (
            f"请严格按用户自定义的分析人设与口吻回复：{clean_custom}。"
            "注意无论采用何种语气，都必须保持客观诚实、不得编造账单数字。"
        )
    else:
        persona_instruction = _PERSONA_INSTRUCTIONS.get(
            persona, _PERSONA_INSTRUCTIONS["rational"]
        )
    headings_tuple = _LOCALIZED_HEADINGS.get(resolved_locale, _REQUIRED_HEADINGS)
    headings = "\n".join(headings_tuple)
    precision_hint = (
        f"展示货币为 {meta.code}（符号 {meta.symbol}，0 位小数整数展示，JSON 中的 *_cents 字段均为主单位×100，展示时除以 100 取整，不要带 .00）。"
        if meta.decimals == 0
        else f"展示货币为 {meta.code}（符号 {meta.symbol}，保留两位小数；JSON 中的 *_cents 字段均为主单位×100，展示时除以 100）。"
    )
    system = (
        "你是「轻账校园（CampusLedger）」的 AI 消费顾问，面向大学生提供账单洞察。\n"
        f"语言要求：{ai_language_directive(resolved_locale)}\n"
        f"人设要求：{persona_instruction}\n"
        "只能引用用户消息 JSON 中的真实金额和统计数字，严禁自行编造数字；若 JSON 中存在 other_currency_totals（未计入主币种预算的其他货币小计），请在亮点/隐患中简要提醒且不要与主币种金额直接相加。\n"
        "输出必须严格包含以下三个 Markdown 二级标题，顺序固定：\n"
        f"{headings}\n"
        f"数据来源：{source_type}。{precision_hint}"
    )
    user = (
        "以下是精确统计与脱敏后的账单数据（JSON）：\n"
        + json.dumps(context, ensure_ascii=False, indent=2, default=str)
    )
    return [
        {"role": "system", "content": system},
        {"role": "user", "content": user},
    ]


def _as_dict(value: Any) -> dict[str, Any]:
    if isinstance(value, dict):
        return value
    if hasattr(value, "model_dump"):
        return value.model_dump()
    return {}


def _build_localized_offline_report(
    *,
    locale: str,
    currency_code: str,
    persona: str,
    source_type: str,
    total_expense_cents: int,
    total_income_cents: int,
    net_balance: int,
    top_category: str,
    top_amount: int,
    budget_limit: int | None,
    budget_status: str,
    budget_ratio: Any,
    latte_combined: int,
    latte_ratio: float,
    takeout_count: int,
    drink_count: int,
    mom_ratio: Any,
    anomalies: list[dict[str, Any]],
    other_currencies: list[dict[str, Any]],
    custom_persona_prompt: str,
) -> str:
    headings = _LOCALIZED_HEADINGS.get(locale, _REQUIRED_HEADINGS)
    fmt = lambda c: format_money(int(c), currency_code)
    exp_s = fmt(total_expense_cents)
    inc_s = fmt(total_income_cents)
    net_s = fmt(net_balance)
    top_s = fmt(top_amount)

    other_parts = [
        f"{item.get('currency')} {format_money(int(item.get('expense_cents') or 0), str(item.get('currency') or 'CNY'))}"
        for item in other_currencies
        if int(item.get("expense_cents") or 0) > 0
    ]

    if locale in {"zh-HK", "zh-MO", "zh-TW"}:
        is_tw = locale == "zh-TW"
        takeout_word = "外送" if is_tw else "外賣"
        bill_word = "帳單" if is_tw else "賬單"
        save_word = "記帳" if is_tw else "記賬"
        intro = (
            f"已記錄你的自訂分析偏好（{custom_persona_prompt}），目前為離線規則簡報。"
            if persona == "custom" and custom_persona_prompt
            else {
                "gentle": f"別著急，{bill_word}只是提醒，不是批評。",
                "rational": f"以下判斷完全基於{bill_word}中的精確統計。",
                "roast": "錢包已經把答案寫在臉上了，我們逐條看。",
            }.get(persona, f"以下判斷完全基於{bill_word}中的精確統計。")
        )
        summary_line = (
            f"本期總支出 {exp_s}，總收入 {inc_s}，淨結餘 {net_s}；支出最高的分類是 {top_category or '其他'}（{top_s}）。"
            if total_expense_cents > 0
            else f"本期{bill_word}支出為 0，消費節奏非常克制。"
        )
        highlights: list[str] = []
        if budget_limit and budget_limit > 0:
            ratio_txt = f"{float(budget_ratio) * 100:.1f}%" if budget_ratio is not None else "--"
            if budget_status == "exceeded":
                highlights.append(f"預算 {fmt(budget_limit)} 已超支，目前支出 {exp_s}，超出 {fmt(total_expense_cents - budget_limit)}。")
            elif budget_status == "warning":
                highlights.append(f"預算 {fmt(budget_limit)}，目前使用率 {ratio_txt}，已接近上限。")
            else:
                highlights.append(f"預算 {fmt(budget_limit)}，目前使用率 {ratio_txt}，仍在安全區間。")
        if total_expense_cents > 0 and latte_combined > 0:
            highlights.append(
                f"{takeout_word}與飲品零食合計 {fmt(latte_combined)}，佔總支出 {latte_ratio * 100:.1f}%（{takeout_word} {takeout_count} 筆、飲品零食 {drink_count} 筆）。"
            )
        if mom_ratio is not None:
            highlights.append(f"較上月支出變化 {float(mom_ratio) * 100:+.1f}%。")
        if other_parts:
            highlights.append(f"另含其他貨幣支出（不計入主幣種預算）：{'、'.join(other_parts)}。")
        if anomalies:
            for item in anomalies[:3]:
                amt = format_money(int(item.get("amount_cents") or 0), currency_code)
                highlights.append(f"- {item.get('date') or ''} {item.get('category') or ''} {amt}：{item.get('reason') or ''}")
        else:
            highlights.append("- 未發現明顯大額異常消費。")
        actions = [
            f"保持每天{save_word}習慣，下週覆盤時對比本週變化。",
            f"若{takeout_word}與零食頻率偏高，先嘗試每週減少 1 次。",
            "逐筆檢視大額支出，為下月設定可執行的分類預算上限。",
        ]
    elif locale == "en":
        intro = (
            f"Custom style noted ({custom_persona_prompt}). Generating an offline rule-based summary. "
            if persona == "custom" and custom_persona_prompt
            else {
                "gentle": "No pressure—your ledger is a guide, not a grade. ",
                "rational": "Here is an objective breakdown based strictly on your recorded totals. ",
                "roast": "Your wallet is speaking loud and clear—let's look at the numbers. ",
            }.get(persona, "Here is an objective breakdown based strictly on your recorded totals. ")
        )
        summary_line = (
            f"Total spending is {exp_s}, income is {inc_s}, net balance is {net_s}; top category is {top_category or 'Other'} ({top_s})."
            if total_expense_cents > 0
            else "Zero spending recorded for this period—very disciplined pace."
        )
        highlights = []
        if budget_limit and budget_limit > 0:
            ratio_txt = f"{float(budget_ratio) * 100:.1f}%" if budget_ratio is not None else "N/A"
            if budget_status == "exceeded":
                highlights.append(f"Budget of {fmt(budget_limit)} exceeded by {fmt(total_expense_cents - budget_limit)} (spent {exp_s}).")
            elif budget_status == "warning":
                highlights.append(f"Budget of {fmt(budget_limit)} is at {ratio_txt}, approaching the limit.")
            else:
                highlights.append(f"Budget of {fmt(budget_limit)} is at {ratio_txt}, safely on track.")
        if total_expense_cents > 0 and latte_combined > 0:
            highlights.append(
                f"Delivery & snacks total {fmt(latte_combined)} ({latte_ratio * 100:.1f}% of spending; {takeout_count} delivery, {drink_count} drinks/snacks)."
            )
        if mom_ratio is not None:
            highlights.append(f"Month-over-month spending change: {float(mom_ratio) * 100:+.1f}%.")
        if other_parts:
            highlights.append(f"Other currencies (excluded from primary budget): {', '.join(other_parts)}.")
        if anomalies:
            for item in anomalies[:3]:
                amt = format_money(int(item.get("amount_cents") or 0), currency_code)
                highlights.append(f"- {item.get('date') or ''} {item.get('category') or ''} {amt}: {item.get('reason') or ''}")
        else:
            highlights.append("- No unusual large expenses detected.")
        actions = [
            "Keep logging daily so next week's comparison stays accurate.",
            "Trim discretionary delivery or drink runs by at least 1–2 times next week.",
            "Review any large purchases and set a realistic weekly cap for your top category.",
        ]
    elif locale == "ja":
        intro = (
            f"カスタムスタイル（{custom_persona_prompt}）を反映したオフライン集計レポートです。"
            if persona == "custom" and custom_persona_prompt
            else {
                "gentle": "焦らなくて大丈夫です。家計簿は気づきのためのツールです。",
                "rational": "記録された正確な集計データに基づいて分析します。",
                "roast": "お財布が正直に語っています。数字を一緒に見直しましょう。",
            }.get(persona, "記録された正確な集計データに基づいて分析します。")
        )
        summary_line = (
            f"今期の総支出は {exp_s}、総収入は {inc_s}、収支は {net_s}。最多カテゴリは「{top_category or 'その他'}」（{top_s}）です。"
            if total_expense_cents > 0
            else "今期の支出は 0 で、とても堅実なペースです。"
        )
        highlights = []
        if budget_limit and budget_limit > 0:
            ratio_txt = f"{float(budget_ratio) * 100:.1f}%" if budget_ratio is not None else "--"
            if budget_status == "exceeded":
                highlights.append(f"予算 {fmt(budget_limit)} を {fmt(total_expense_cents - budget_limit)} 超過しています（現在 {exp_s}）。")
            elif budget_status == "warning":
                highlights.append(f"予算 {fmt(budget_limit)} に対して使用率 {ratio_txt}。上限に近づいています。")
            else:
                highlights.append(f"予算 {fmt(budget_limit)} に対して使用率 {ratio_txt}。安全な範囲内です。")
        if total_expense_cents > 0 and latte_combined > 0:
            highlights.append(
                f"デリバリー・カフェ間食の合計は {fmt(latte_combined)}（全体の {latte_ratio * 100:.1f}%）。"
            )
        if mom_ratio is not None:
            highlights.append(f"前月比の支出増減：{float(mom_ratio) * 100:+.1f}%。")
        if other_parts:
            highlights.append(f"主通貨予算外の外貨支出：{'、'.join(other_parts)}。")
        if anomalies:
            for item in anomalies[:3]:
                amt = format_money(int(item.get("amount_cents") or 0), currency_code)
                highlights.append(f"- {item.get('date') or ''} {item.get('category') or ''} {amt}：{item.get('reason') or ''}")
        else:
            highlights.append("- 目立った高額の異常支出はありませんでした。")
        actions = [
            "毎日コツコツ記録を続け、来週の変化を比較しましょう。",
            "デリバリーやカフェ利用を来週は1〜2回控えてみましょう。",
            "上位カテゴリに週単位の上限を設定し、残高をこまめに確認しましょう。",
        ]
    elif locale == "es":
        intro = (
            f"Preferencia personalizada aplicada ({custom_persona_prompt}). Resumen sin conexión: "
            if persona == "custom" and custom_persona_prompt
            else {
                "gentle": "Sin presión: tus registros son una guía para mejorar poco a poco. ",
                "rational": "Este resumen se basa exclusivamente en tus cifras registradas. ",
                "roast": "Tu cartera ya dio el veredicto: revisemos los números uno por uno. ",
            }.get(persona, "Este resumen se basa exclusivamente en tus cifras registradas. ")
        )
        summary_line = (
            f"Gasto total {exp_s}, ingresos {inc_s}, balance neto {net_s}; la categoría principal fue {top_category or 'Otros'} ({top_s})."
            if total_expense_cents > 0
            else "No registraste gastos en este período."
        )
        highlights = []
        if budget_limit and budget_limit > 0:
            ratio_txt = f"{float(budget_ratio) * 100:.1f}%" if budget_ratio is not None else "--"
            if budget_status == "exceeded":
                highlights.append(f"Presupuesto de {fmt(budget_limit)} superado en {fmt(total_expense_cents - budget_limit)} (gastado {exp_s}).")
            elif budget_status == "warning":
                highlights.append(f"Presupuesto de {fmt(budget_limit)} al {ratio_txt}, cerca del límite.")
            else:
                highlights.append(f"Presupuesto de {fmt(budget_limit)} al {ratio_txt}, en zona segura.")
        if total_expense_cents > 0 and latte_combined > 0:
            highlights.append(
                f"Comida a domicilio y snacks suman {fmt(latte_combined)} ({latte_ratio * 100:.1f}% del gasto)."
            )
        if mom_ratio is not None:
            highlights.append(f"Variación mensual del gasto: {float(mom_ratio) * 100:+.1f}%.")
        if other_parts:
            highlights.append(f"Otras monedas (fuera del presupuesto principal): {', '.join(other_parts)}.")
        if anomalies:
            for item in anomalies[:3]:
                amt = format_money(int(item.get("amount_cents") or 0), currency_code)
                highlights.append(f"- {item.get('date') or ''} {item.get('category') or ''} {amt}: {item.get('reason') or ''}")
        else:
            highlights.append("- No se detectaron gastos atípicos elevados.")
        actions = [
            "Mantén el registro diario para comparar tu progreso la próxima semana.",
            "Reduce al menos 1 o 2 pedidos de comida o bebidas esta semana.",
            "Fija un tope semanal para tu categoría de mayor gasto.",
        ]
    else:  # de
        intro = (
            f"Eigener Stil berücksichtigt ({custom_persona_prompt}). Offline-Regelbericht: "
            if persona == "custom" and custom_persona_prompt
            else {
                "gentle": "Kein Stress – dein Haushaltsbuch hilft Schritt für Schritt. ",
                "rational": "Diese Auswertung basiert ausschließlich auf deinen exakten Buchungen. ",
                "roast": "Dein Kontostand spricht Klartext – schauen wir uns die Zahlen an. ",
            }.get(persona, "Diese Auswertung basiert ausschließlich auf deinen exakten Buchungen. ")
        )
        summary_line = (
            f"Gesamtausgaben {exp_s}, Einnahmen {inc_s}, Saldo {net_s}; größte Kategorie: {top_category or 'Sonstiges'} ({top_s})."
            if total_expense_cents > 0
            else "In diesem Zeitraum wurden keine Ausgaben erfasst."
        )
        highlights = []
        if budget_limit and budget_limit > 0:
            ratio_txt = f"{float(budget_ratio) * 100:.1f}%" if budget_ratio is not None else "--"
            if budget_status == "exceeded":
                highlights.append(f"Budget von {fmt(budget_limit)} um {fmt(total_expense_cents - budget_limit)} überschritten (Ausgaben {exp_s}).")
            elif budget_status == "warning":
                highlights.append(f"Budget von {fmt(budget_limit)} zu {ratio_txt} genutzt – nahe am Limit.")
            else:
                highlights.append(f"Budget von {fmt(budget_limit)} zu {ratio_txt} genutzt – im grünen Bereich.")
        if total_expense_cents > 0 and latte_combined > 0:
            highlights.append(
                f"Lieferessen & Snacks summieren sich auf {fmt(latte_combined)} ({latte_ratio * 100:.1f}% der Ausgaben)."
            )
        if mom_ratio is not None:
            highlights.append(f"Veränderung zum Vormonat: {float(mom_ratio) * 100:+.1f}%.")
        if other_parts:
            highlights.append(f"Weitere Währungen (nicht im Hauptbudget): {', '.join(other_parts)}.")
        if anomalies:
            for item in anomalies[:3]:
                amt = format_money(int(item.get("amount_cents") or 0), currency_code)
                highlights.append(f"- {item.get('date') or ''} {item.get('category') or ''} {amt}: {item.get('reason') or ''}")
        else:
            highlights.append("- Keine ungewöhnlich hohen Einzelausgaben erkannt.")
        actions = [
            "Buche weiter täglich, um nächste Woche direkt vergleichen zu können.",
            "Spare nächste Woche mindestens 1–2 Liefer- oder Snack-Bestellungen ein.",
            "Setze ein realistisches Wochenlimit für deine größte Ausgabenkategorie.",
        ]

    return "\n".join(
        [
            headings[0],
            intro + summary_line,
            "",
            headings[1],
            *highlights,
            "",
            headings[2],
            *[f"{idx}. {act}" for idx, act in enumerate(actions, 1)],
        ]
    )


def build_offline_fallback_report(
    summary: dict[str, Any],
    persona: str,
    source_type: str = "monthly_db",
    custom_persona_prompt: str | None = None,
    *,
    locale: str = DEFAULT_LOCALE,
    currency_code: str = DEFAULT_CURRENCY,
) -> str:
    """基于精确统计生成三段式离线简报，无需任何 API Key。"""
    resolved_locale = resolve_locale(locale)
    stats = _as_dict(summary.get("summary_stats")) or summary
    resolved_currency = resolve_default_currency(
        explicit=currency_code or str(stats.get("currency_code") or DEFAULT_CURRENCY)
    )
    total_expense_cents = int(stats.get("total_expense_cents") or 0)
    total_income_cents = int(stats.get("total_income_cents") or 0)
    net_balance = stats.get("net_balance_cents")
    if net_balance is None:
        net_balance = total_income_cents - total_expense_cents
    net_balance = int(net_balance)

    category_breakdown = [
        _as_dict(item)
        for item in (stats.get("category_breakdown") or [])
    ]
    latte_factor = _as_dict(stats.get("latte_factor"))
    anomalies = [
        _as_dict(item) for item in (stats.get("anomalies") or [])
    ]
    other_currencies = [
        _as_dict(item) for item in (stats.get("other_currency_totals") or [])
    ]
    budget_limit = stats.get("budget_limit_cents")
    budget_status = str(stats.get("budget_status") or "")
    mom_ratio = stats.get("mom_expense_delta_ratio")
    total_rows = stats.get("total_rows")
    date_range = summary.get("date_range") or stats.get("date_range")

    clean_custom = (custom_persona_prompt or "").strip()[:80]
    top_category = ""
    top_amount = 0
    if category_breakdown:
        top_item = max(
            category_breakdown,
            key=lambda item: int(item.get("amount_cents") or 0),
        )
        top_category = str(top_item.get("category") or "")
        top_amount = int(top_item.get("amount_cents") or 0)

    if resolved_locale != DEFAULT_LOCALE:
        return _build_localized_offline_report(
            locale=resolved_locale,
            currency_code=resolved_currency,
            persona=persona,
            source_type=source_type,
            total_expense_cents=total_expense_cents,
            total_income_cents=total_income_cents,
            net_balance=net_balance,
            top_category=top_category,
            top_amount=top_amount,
            budget_limit=int(budget_limit) if budget_limit is not None else None,
            budget_status=budget_status,
            budget_ratio=stats.get("budget_used_ratio"),
            latte_combined=int(latte_factor.get("combined_cents") or 0),
            latte_ratio=float(latte_factor.get("combined_ratio") or 0.0),
            takeout_count=int(latte_factor.get("takeout_count") or 0),
            drink_count=int(latte_factor.get("drink_snack_count") or 0),
            mom_ratio=mom_ratio,
            anomalies=anomalies,
            other_currencies=other_currencies,
            custom_persona_prompt=clean_custom,
        )

    fmt = lambda c: format_money(int(c), resolved_currency)
    if persona == "custom" and clean_custom:
        persona_intro = f"已记录你的自定义分析偏好（{clean_custom}），当前为离线规则简报，以下基于精确统计输出。"
    else:
        persona_intro = {
            "gentle": "别着急，账单只是提醒，不是批评。",
            "rational": "以下判断只基于账单中的精确统计。",
            "roast": "钱包已经把答案写脸上了，咱们逐条看。",
        }.get(persona, "以下判断只基于账单中的精确统计。")

    if total_expense_cents > 0:
        summary_line = (
            f"本期总支出 {fmt(total_expense_cents)}，"
            f"总收入 {fmt(total_income_cents)}，"
            f"净结余 {fmt(net_balance)}；"
            f"支出最高的分类是{top_category or '其他'}"
            f"（{fmt(top_amount)}）。"
        )
    else:
        summary_line = "本期账单支出为 0，消费节奏非常克制。"

    highlights: list[str] = []
    if source_type == "exported_file":
        file_notes: list[str] = []
        if date_range:
            file_notes.append(f"区间 {date_range}")
        if total_rows is not None:
            file_notes.append(f"共 {int(total_rows)} 条有效记录")
        if file_notes:
            highlights.append("本次导出账单" + "，".join(file_notes) + "。")

    if budget_limit is not None and int(budget_limit) > 0:
        limit = int(budget_limit)
        ratio = stats.get("budget_used_ratio")
        ratio_text = (
            f"{float(ratio) * 100:.1f}%"
            if ratio is not None
            else "未知"
        )
        if budget_status == "exceeded":
            over = total_expense_cents - limit
            highlights.append(
                f"预算 {fmt(limit)} 已超支，当前支出 "
                f"{fmt(total_expense_cents)}，超出 "
                f"{fmt(over)}。"
            )
        elif budget_status == "warning":
            highlights.append(
                f"预算 {fmt(limit)}，当前使用率 "
                f"{ratio_text}，已接近上限。"
            )
        elif budget_status == "ok":
            highlights.append(
                f"预算 {fmt(limit)}，当前使用率 "
                f"{ratio_text}，仍在安全区间。"
            )

    latte_combined = int(latte_factor.get("combined_cents") or 0)
    if total_expense_cents > 0 and latte_combined > 0:
        latte_ratio = float(latte_factor.get("combined_ratio") or 0.0)
        highlights.append(
            "外卖聚餐与奶茶零食合计 "
            f"{fmt(latte_combined)}，"
            f"占总支出的 {latte_ratio * 100:.1f}%（外卖 "
            f"{int(latte_factor.get('takeout_count') or 0)} 笔、"
            f"奶茶零食 {int(latte_factor.get('drink_snack_count') or 0)} 笔）。"
        )

    if mom_ratio is not None:
        highlights.append(
            f"环比上月支出变化 {float(mom_ratio) * 100:+.1f}%。"
        )

    other_parts = [
        f"{item.get('currency')} {format_money(int(item.get('expense_cents') or 0), str(item.get('currency') or 'CNY'))}"
        for item in other_currencies
        if int(item.get("expense_cents") or 0) > 0
    ]
    if other_parts:
        highlights.append(
            f"另含其他币种支出（未计入主币种预算）：{'、'.join(other_parts)}。"
        )

    if anomalies:
        for anomaly in anomalies[:3]:
            date_text = str(anomaly.get("date") or "")
            category_text = str(anomaly.get("category") or "")
            formatted_amount = str(
                anomaly.get("amount_formatted")
                or fmt(int(anomaly.get("amount_cents") or 0))
            )
            reason_text = str(anomaly.get("reason") or "")
            desc_text = str(
                anomaly.get("redacted_desc") or anomaly.get("desc") or ""
            )
            line = (
                f"- {date_text} {category_text} {formatted_amount}："
                f"{reason_text}"
            )
            if desc_text:
                line = f"{line}（{desc_text}）"
            highlights.append(line)
    else:
        highlights.append("- 未发现明显大额异常消费。")

    actions: list[str] = []
    if total_expense_cents == 0:
        actions.append("本期账单较少，先保持每天记账，积累一周数据后再判断。")
    if latte_combined > 0:
        actions.append("外卖与奶茶零食属于可控弹性支出，可先尝试每周减少 1 次。")
    if budget_status == "exceeded":
        actions.append("预算已超支，优先暂停非必需消费，并给高额分类设周上限。")
    elif budget_status == "warning":
        actions.append("预算接近上限，接下来优先压缩大额可选消费。")
    elif budget_status == "ok" and budget_limit:
        actions.append("预算仍在安全区间，保持当前节奏并继续记账。")
    if anomalies:
        actions.append("逐笔复盘大额异常，确认是否为一次性必要支出。")
    if len(actions) < 3:
        actions.append("继续每天记账，下周复盘时对比本周数据。")
    if len(actions) < 3:
        actions.append("给下月设置一个可执行的小额预算目标，并每天核对余额。")
    if len(actions) < 3:
        actions.append("把本周支出按分类复盘一次，找出最容易削减的一类。")

    lines = [
        _REQUIRED_HEADINGS[0],
        persona_intro + summary_line,
        "",
        _REQUIRED_HEADINGS[1],
        *highlights,
        "",
        _REQUIRED_HEADINGS[2],
        *[f"{index}. {action}" for index, action in enumerate(actions[:4], 1)],
    ]
    return "\n".join(lines)
