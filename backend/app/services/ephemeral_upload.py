"""账单上传受控临时文件与「解析完即焚」管理器。

设计目标：
1. 支持最大 50MB 账单文件分块流式接收，避免在 2C2G 小内存容器上一次性把 50MB
   读成常驻内存 bytes 缓冲区导致 OOM；
2. 接收完毕后立即关闭 Starlette/FastAPI 的 UploadFile（及时销毁底层
   SpooledTemporaryFile）；
3. 无论正常解析、大小超限、格式错误还是中途抛错，退出上下文时都在 finally 中
   立即物理删除临时文件，保证服务器零文件残留。
"""

from __future__ import annotations

import os
import tempfile
from collections.abc import AsyncIterator, Iterator
from contextlib import asynccontextmanager, contextmanager
from pathlib import Path

from fastapi import UploadFile

MAX_BILL_UPLOAD_MB = 50
MAX_BILL_UPLOAD_BYTES = MAX_BILL_UPLOAD_MB * 1024 * 1024
UPLOAD_CHUNK_BYTES = 64 * 1024
TEMP_FILE_PREFIX = "campus_ledger_bill_"

_ALLOWED_TEMP_SUFFIXES = {".csv", ".xlsx"}


class BillFileTooLargeError(ValueError):
    """上传账单文件超过允许的大小上限。"""


def _format_limit_detail(max_bytes: int) -> str:
    if max_bytes > 0 and max_bytes % (1024 * 1024) == 0:
        return f"账单文件超过 {max_bytes // (1024 * 1024)}MB 上限"
    return f"账单文件超过大小上限（{max_bytes} 字节）"


def _safe_temp_suffix(filename: str | None) -> str:
    suffix = Path(filename or "").suffix.lower()
    return suffix if suffix in _ALLOWED_TEMP_SUFFIXES else ".tmp"


def _safe_unlink(path: Path | None) -> None:
    if path is None:
        return
    try:
        os.unlink(path)
    except OSError:
        pass


def _close_sync_upload(upload_file: UploadFile) -> None:
    try:
        upload_file.file.close()
    except Exception:
        pass


@contextmanager
def ephemeral_bill_upload(
    upload_file: UploadFile,
    *,
    max_bytes: int = MAX_BILL_UPLOAD_BYTES,
    temp_dir: Path | None = None,
) -> Iterator[Path]:
    """同步路由使用的流式落临时文件上下文：退出时立即物理删除临时文件。"""
    suffix = _safe_temp_suffix(upload_file.filename)
    temp_path: Path | None = None
    total_bytes = 0

    try:
        with tempfile.NamedTemporaryFile(
            mode="wb",
            prefix=TEMP_FILE_PREFIX,
            suffix=suffix,
            dir=str(temp_dir) if temp_dir is not None else None,
            delete=False,
        ) as handle:
            temp_path = Path(handle.name)
            while True:
                chunk = upload_file.file.read(UPLOAD_CHUNK_BYTES)
                if not chunk:
                    break
                total_bytes += len(chunk)
                if total_bytes > max_bytes:
                    raise BillFileTooLargeError(_format_limit_detail(max_bytes))
                handle.write(chunk)

        # 立即释放 FastAPI/Starlette UploadFile 的底层 SpooledTemporaryFile
        _close_sync_upload(upload_file)
        yield temp_path
    finally:
        _close_sync_upload(upload_file)
        _safe_unlink(temp_path)


@asynccontextmanager
async def async_ephemeral_bill_upload(
    upload_file: UploadFile,
    *,
    max_bytes: int = MAX_BILL_UPLOAD_BYTES,
    temp_dir: Path | None = None,
) -> AsyncIterator[Path]:
    """异步路由使用的流式落临时文件上下文：解析/脱敏完成后立即物理删除临时文件。"""
    suffix = _safe_temp_suffix(upload_file.filename)
    temp_path: Path | None = None
    total_bytes = 0

    try:
        with tempfile.NamedTemporaryFile(
            mode="wb",
            prefix=TEMP_FILE_PREFIX,
            suffix=suffix,
            dir=str(temp_dir) if temp_dir is not None else None,
            delete=False,
        ) as handle:
            temp_path = Path(handle.name)
            while True:
                chunk = await upload_file.read(UPLOAD_CHUNK_BYTES)
                if not chunk:
                    break
                total_bytes += len(chunk)
                if total_bytes > max_bytes:
                    raise BillFileTooLargeError(_format_limit_detail(max_bytes))
                handle.write(chunk)

        # 立即释放 UploadFile 底层临时缓冲，避免分析/外部 AI 调用期间占磁盘与内存
        try:
            await upload_file.close()
        except Exception:
            pass
        yield temp_path
    finally:
        try:
            await upload_file.close()
        except Exception:
            pass
        _safe_unlink(temp_path)
