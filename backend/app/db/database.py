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


def _sqlite_existing_columns(connection, table_name: str) -> set[str]:
    """读取 SQLite 表的现有列名（PRAGMA table_info）。"""
    rows = connection.exec_driver_sql(f"PRAGMA table_info({table_name})").fetchall()
    return {str(row[1]) for row in rows}


def _migrate_ai_reports_title(engine: Engine) -> None:
    """幂等轻量列迁移：为历史 ai_reports 表补 title 列，零丢数据。"""
    with engine.begin() as connection:
        if engine.dialect.name != "sqlite":
            return
        columns = _sqlite_existing_columns(connection, "ai_reports")
        if not columns or "title" in columns:
            return
        connection.exec_driver_sql(
            "ALTER TABLE ai_reports ADD COLUMN title VARCHAR(128) "
            "NOT NULL DEFAULT ''"
        )


def _migrate_transactions_tags_json(engine: Engine) -> None:
    """幂等轻量列迁移：为历史 transactions 表补 tags_json 列，零丢数据。"""
    with engine.begin() as connection:
        if engine.dialect.name != "sqlite":
            return
        columns = _sqlite_existing_columns(connection, "transactions")
        if not columns or "tags_json" in columns:
            return
        connection.exec_driver_sql(
            "ALTER TABLE transactions ADD COLUMN tags_json TEXT "
            "NOT NULL DEFAULT '[]'"
        )


def _migrate_split_bills_synced_transaction_id(engine: Engine) -> None:
    """幂等轻量列迁移：为历史 split_bills 表补 synced_transaction_id 列。"""
    with engine.begin() as connection:
        if engine.dialect.name != "sqlite":
            return
        columns = _sqlite_existing_columns(connection, "split_bills")
        if not columns or "synced_transaction_id" in columns:
            return
        connection.exec_driver_sql(
            "ALTER TABLE split_bills ADD COLUMN synced_transaction_id "
            "INTEGER DEFAULT NULL"
        )


def _migrate_users_email_columns(engine: Engine) -> None:
    """幂等轻量列迁移：为历史 users 表补 email 与 email_verified 列并建唯一索引。"""
    with engine.begin() as connection:
        if engine.dialect.name != "sqlite":
            return
        columns = _sqlite_existing_columns(connection, "users")
        if not columns:
            return
        if "email" not in columns:
            connection.exec_driver_sql(
                "ALTER TABLE users ADD COLUMN email VARCHAR(254) DEFAULT NULL"
            )
        if "email_verified" not in columns:
            connection.exec_driver_sql(
                "ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT 0"
            )
        connection.exec_driver_sql(
            "CREATE UNIQUE INDEX IF NOT EXISTS ix_users_email ON users (email)"
        )


def _migrate_transactions_currency(engine: Engine) -> None:
    """幂等轻量列迁移：为历史 transactions 表补可空 currency 列（NULL 表示跟随默认货币）。"""
    with engine.begin() as connection:
        if engine.dialect.name != "sqlite":
            return
        columns = _sqlite_existing_columns(connection, "transactions")
        if not columns:
            return
        if "currency" not in columns:
            connection.exec_driver_sql(
                "ALTER TABLE transactions ADD COLUMN currency VARCHAR(8) DEFAULT NULL"
            )
        connection.exec_driver_sql(
            "CREATE INDEX IF NOT EXISTS ix_transactions_currency ON transactions (currency)"
        )


def init_db(target_engine: Engine | None = None) -> None:
    """创建全部数据表（幂等），并对历史库做轻量列迁移。"""
    from app.db import models  # noqa: F401  导入以注册全部模型

    engine = target_engine if target_engine is not None else get_engine()
    Base.metadata.create_all(bind=engine)
    _migrate_ai_reports_title(engine)
    _migrate_transactions_tags_json(engine)
    _migrate_transactions_currency(engine)
    _migrate_split_bills_synced_transaction_id(engine)
    _migrate_users_email_columns(engine)


def get_db() -> Iterator[Session]:
    """FastAPI 依赖：提供请求级会话并在结束时关闭。"""
    db = get_session_factory()()
    try:
        yield db
    finally:
        db.close()
