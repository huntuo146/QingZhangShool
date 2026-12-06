"""FastAPI 应用入口：生命周期建表、健康检查与路由挂载。"""

from __future__ import annotations

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.api import ai, analytics, auth, bills, demo, splits
from app.db.database import init_db

APP_VERSION = "1.0.0"


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """应用启动时初始化 SQLite 数据表。"""
    init_db()
    yield


app = FastAPI(
    title="轻账校园 CampusLedger API",
    version=APP_VERSION,
    lifespan=lifespan,
)

app.include_router(auth.router)
app.include_router(demo.router)
app.include_router(bills.router)
app.include_router(analytics.router)
app.include_router(splits.router)
app.include_router(ai.router)


@app.get("/health")
def health() -> dict[str, str]:
    """健康检查。"""
    return {"status": "ok", "version": APP_VERSION}
