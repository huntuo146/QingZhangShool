"""OCR 服务编排：信号量串行、图片校验压缩、子进程调度与临时文件清理。"""

from __future__ import annotations

import asyncio
import json
import os
import sys
import tempfile
from pathlib import Path
from typing import Any, Literal

import cv2
import numpy as np

from app.core.config import get_settings
from app.schemas.splits import OcrResponse
from app.services.ocr_parser import OcrTextBox, parse_ocr_boxes

MAX_IMAGE_BYTES = 10 * 1024 * 1024

_ocr_semaphore = asyncio.Semaphore(1)
_semaphore_loop: asyncio.AbstractEventLoop | None = None


def _get_ocr_semaphore() -> asyncio.Semaphore:
    """同一事件循环内复用模块级信号量；跨循环（测试客户端）时安全重建。"""
    global _ocr_semaphore, _semaphore_loop
    try:
        loop = asyncio.get_running_loop()
    except RuntimeError:
        return _ocr_semaphore
    if _semaphore_loop is not loop:
        _ocr_semaphore = asyncio.Semaphore(1)
        _semaphore_loop = loop
    return _ocr_semaphore


def _decode_worker_output(stdout: bytes) -> dict[str, Any]:
    text = stdout.decode("utf-8", errors="replace").strip()
    if text:
        try:
            payload = json.loads(text)
        except json.JSONDecodeError:
            payload = None
        if isinstance(payload, dict) and "boxes" in payload:
            return payload
    for line in reversed(text.splitlines()):
        line = line.strip()
        if not line.startswith("{"):
            continue
        try:
            payload = json.loads(line)
        except json.JSONDecodeError:
            continue
        if isinstance(payload, dict) and "boxes" in payload:
            return payload
    raise RuntimeError("OCR 子进程输出格式无效")


async def _invoke_ocr_worker(
    image_path: str, mode: str, timeout_sec: int
) -> dict[str, Any]:
    """以独立 Python 子进程运行 OCR，超时立即强杀（便于测试 mock）。"""
    backend_root = str(Path(__file__).resolve().parents[2])
    env = os.environ.copy()
    existing_path = env.get("PYTHONPATH", "")
    env["PYTHONPATH"] = (
        backend_root + (os.pathsep + existing_path if existing_path else "")
    )

    process = await asyncio.create_subprocess_exec(
        sys.executable,
        "-m",
        "app.services.ocr_worker",
        image_path,
        mode,
        stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.PIPE,
        env=env,
    )
    try:
        stdout, stderr = await asyncio.wait_for(
            process.communicate(), timeout=timeout_sec
        )
    except asyncio.TimeoutError:
        process.kill()
        await process.wait()
        raise TimeoutError("OCR 子进程执行超时") from None

    if process.returncode != 0:
        detail = stderr.decode("utf-8", errors="replace").strip()[:500]
        raise RuntimeError(f"OCR 子进程异常退出：{detail}")
    return _decode_worker_output(stdout)


async def run_ocr_on_image(
    content: bytes,
    filename: str,
    mode: Literal["auto", "receipt", "takeout"] = "auto",
) -> OcrResponse:
    """校验图片、按需压缩，再串行调用子进程 OCR 并解析版面。"""
    del filename
    if not content or len(content) > MAX_IMAGE_BYTES:
        raise ValueError("图片大小必须在 0 到 10MB 之间")

    image = cv2.imdecode(
        np.frombuffer(content, dtype=np.uint8), cv2.IMREAD_COLOR
    )
    if image is None:
        raise ValueError("无效或损坏的图片文件")

    settings = get_settings()
    max_edge = int(settings.ocr_max_image_edge)
    height, width = image.shape[:2]
    if max(height, width) > max_edge:
        scale = max_edge / float(max(height, width))
        image = cv2.resize(
            image,
            (
                max(1, int(round(width * scale))),
                max(1, int(round(height * scale))),
            ),
            interpolation=cv2.INTER_AREA,
        )

    temp_path: str | None = None
    try:
        file_descriptor, temp_path = tempfile.mkstemp(
            prefix="campusledger_ocr_", suffix=".jpg"
        )
        os.close(file_descriptor)
        success, encoded = cv2.imencode(
            ".jpg", image, [int(cv2.IMWRITE_JPEG_QUALITY), 85]
        )
        if not success:
            raise ValueError("图片编码失败")
        with open(temp_path, "wb") as handle:
            handle.write(encoded.tobytes())

        async with _get_ocr_semaphore():
            payload = await _invoke_ocr_worker(
                temp_path, mode, int(settings.ocr_subprocess_timeout_sec)
            )

        boxes: list[OcrTextBox] = []
        for item in payload.get("boxes") or []:
            raw_box = item.get("box") or []
            points = [
                [float(point[0]), float(point[1])]
                for point in raw_box
                if isinstance(point, (list, tuple)) and len(point) >= 2
            ]
            if not points:
                continue
            boxes.append(
                OcrTextBox(
                    text=str(item.get("text") or ""),
                    box=points,
                    score=float(item.get("score") or 0.0),
                )
            )

        image_height, image_width = image.shape[:2]
        result_width = int(payload.get("width") or image_width)
        result_height = int(payload.get("height") or image_height)
        return parse_ocr_boxes(
            boxes, result_width, result_height, mode=mode
        )
    finally:
        if temp_path and os.path.exists(temp_path):
            try:
                os.remove(temp_path)
            except OSError:
                pass
