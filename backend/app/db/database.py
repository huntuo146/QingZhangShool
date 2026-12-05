"""SQLite 引擎、会话工厂与 FastAPI 数据库依赖。"""

from __future__ import annotations

from collections.abc import Iterator
from pathlib import Path

from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from app.core.config import get_settings


class Base(DeclarativeBase):
    """全部 ORM 模型的声明式基类。"""


def create_engine_for_path(db_path: str) -> Engine:
    """为指定 SQLite 文件创建引擎，并在每次连接时开启外键约束。"""
    target = Path(db_path).expanduser()
    target.parent.mkdir(parents=True, exist_ok=True)
    engine = create_engine(
        f"sqlite:///{target.as_posix()}",
        connect_args={"check_same_thread": False},
    )

    @event.listens_for(engine, "connect")
    def _set_sqlite_pragma(dbapi_connection, connection_record) -> None:
        cursor = dbapi_connection.cursor()
        try:
            cursor.execute("PRAGMA foreign_keys=ON")
        finally:
            cursor.close()

    return engine


_default_engine: Engine | None = None
_default_session_factory: sessionmaker[Session] | None = None


def get_engine() -> Engine:
    """返回按当前配置懒加载的默认引擎。"""
    global _default_engine
    if _default_engine is None:
        _default_engine = create_engine_for_path(get_settings().db_path)
    return _default_engine


def get_session_factory() -> sessionmaker[Session]:
    """返回绑定默认引擎的会话工厂。"""
    global _default_session_factory
    if _default_session_factory is None:
        _default_session_factory = sessionmaker(
            bind=get_engine(),
            autocommit=False,
            autoflush=False,
            expire_on_commit=False,
        )
    return _default_session_factory


def init_db(target_engine: Engine | None = None) -> None:
    """创建全部数据表（幂等）。"""
    from app.db import models  # noqa: F401  导入以注册全部模型

    engine = target_engine if target_engine is not None else get_engine()
    Base.metadata.create_all(bind=engine)


def get_db() -> Iterator[Session]:
    """FastAPI 依赖：提供请求级会话并在结束时关闭。"""
    db = get_session_factory()()
    try:
        yield db
    finally:
        db.close()
