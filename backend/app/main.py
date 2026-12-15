"""FastAPI 应用入口：生命周期建表、健康检查与路由挂载。"""

from __future__ import annotations

import os
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles

from app.api import ai, analytics, auth, bills, demo, goals, recurring, splits
from app.db.database import init_db

APP_VERSION = "1.0.0"


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """应用启动时初始化 SQLite 数据表。"""
    init_db()
    yield


_ENABLE_DOCS = os.getenv("ENABLE_DOCS", "true").strip().lower() in {"1", "true", "yes", "on"}

app = FastAPI(
    title="轻账校园 CampusLedger API",
    version=APP_VERSION,
    lifespan=lifespan,
    docs_url="/docs" if _ENABLE_DOCS else None,
    redoc_url="/redoc" if _ENABLE_DOCS else None,
    openapi_url="/openapi.json" if _ENABLE_DOCS else None,
)

app.include_router(auth.router)
app.include_router(demo.router)
app.include_router(bills.router)
app.include_router(analytics.router)
app.include_router(splits.router)
app.include_router(ai.router)
app.include_router(recurring.router)
app.include_router(goals.router)

_STATIC_DIR = Path(__file__).resolve().parent / "static"
if _STATIC_DIR.is_dir():
    app.mount("/static", StaticFiles(directory=str(_STATIC_DIR)), name="static")


@app.get("/health")
def health() -> dict[str, str]:
    """健康检查。"""
    return {"status": "ok", "version": APP_VERSION}
