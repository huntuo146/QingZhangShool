"""v3 无损迁移验收测试：历史 SQLite 表自动补齐新列且保留原数据。"""

from __future__ import annotations

import sqlite3
from pathlib import Path

import pytest
from sqlalchemy import inspect, text
from sqlalchemy.orm import Session

from app.db.database import create_engine_for_path, init_db


def test_init_db_migrates_legacy_columns_without_data_loss(
    tmp_path: Path,
) -> None:
    db_path = tmp_path / "legacy.db"
    connection = sqlite3.connect(db_path)
    try:
        connection.executescript(
            """
            CREATE TABLE users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username VARCHAR(32) NOT NULL UNIQUE,
                password_hash VARCHAR(256) NOT NULL,
                created_at DATETIME NOT NULL
            );
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                occurred_at DATETIME NOT NULL,
                direction VARCHAR(16) NOT NULL,
                amount_cents INTEGER NOT NULL,
                merchant VARCHAR(128) NOT NULL DEFAULT '',
                item_desc VARCHAR(256) NOT NULL DEFAULT '',
                category VARCHAR(64) NOT NULL,
                note VARCHAR(512) NOT NULL DEFAULT '',
                source VARCHAR(32) NOT NULL,
                dedup_hash VARCHAR(64) NOT NULL,
                is_demo BOOLEAN NOT NULL DEFAULT 0,
                created_at DATETIME NOT NULL
            );
            CREATE TABLE split_bills (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                group_id INTEGER NOT NULL,
                title VARCHAR(128) NOT NULL,
                bill_date DATE NOT NULL,
                payer_name VARCHAR(64) NOT NULL,
                extra_fee_cents INTEGER NOT NULL DEFAULT 0,
                total_cents INTEGER NOT NULL,
                is_settled BOOLEAN NOT NULL DEFAULT 0,
                is_demo BOOLEAN NOT NULL DEFAULT 0,
                created_at DATETIME NOT NULL
            );
            INSERT INTO users (id, username, password_hash, created_at)
            VALUES (1, 'legacy', 'hash', '2025-01-01 00:00:00');
            INSERT INTO transactions (
                id, user_id, occurred_at, direction, amount_cents,
                merchant, item_desc, category, note, source, dedup_hash,
                is_demo, created_at
            ) VALUES (
                1, 1, '2025-01-02 12:00:00', 'expense', 1500,
                '旧食堂', '午饭', '食堂正餐', '', 'manual', 'legacy-hash',
                0, '2025-01-02 12:00:00'
            );
            INSERT INTO split_bills (
                id, user_id, group_id, title, bill_date, payer_name,
                extra_fee_cents, total_cents, is_settled, is_demo, created_at
            ) VALUES (
                1, 1, 1, '旧分账', '2025-01-03', '我',
                0, 2000, 0, 0, '2025-01-03 12:00:00'
            );
            """
        )
        connection.commit()
    finally:
        connection.close()

    engine = create_engine_for_path(str(db_path))
    try:
        init_db(engine)
        # 重复执行必须幂等
        init_db(engine)

        table_names = set(inspect(engine).get_table_names())
        assert {
            "transactions",
            "split_bills",
            "category_budgets",
            "recurring_rules",
            "savings_goals",
            "email_verification_codes",
        } <= table_names

        user_columns = {column["name"] for column in inspect(engine).get_columns("users")}
        assert {"email", "email_verified"} <= user_columns
        tx_columns = {column["name"] for column in inspect(engine).get_columns("transactions")}
        assert "tags_json" in tx_columns
        split_columns = {column["name"] for column in inspect(engine).get_columns("split_bills")}
        assert "synced_transaction_id" in split_columns

        with engine.connect() as db_connection:
            user_row = db_connection.execute(
                text("SELECT username, email, email_verified FROM users WHERE id = 1")
            ).one()
            assert user_row[0] == "legacy"
            assert user_row[1] is None
            assert user_row[2] == 0
            tx_row = db_connection.execute(
                text(
                    "SELECT merchant, amount_cents, tags_json "
                    "FROM transactions WHERE id = 1"
                )
            ).one()
            assert tx_row[0] == "旧食堂"
            assert tx_row[1] == 1500
            assert tx_row[2] == "[]"

            split_row = db_connection.execute(
                text(
                    "SELECT title, total_cents, synced_transaction_id "
                    "FROM split_bills WHERE id = 1"
                )
            ).one()
            assert split_row[0] == "旧分账"
            assert split_row[1] == 2000
            assert split_row[2] is None
    finally:
        engine.dispose()


def test_legacy_users_keep_data_and_can_bind_email_after_migration(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    """线上 3 个无邮箱老用户：迁移补列幂等无损，且迁移后可补绑邮箱。"""
    from fastapi.testclient import TestClient

    from app.core.security import hash_password
    from app.db.database import get_db
    from app.main import app
    from app.services.captcha_service import auth_rate_limiter, email_ip_rate_limiter
    from app.services.email_service import (
        clear_console_email_outbox,
        get_latest_console_code,
    )

    db_path = tmp_path / "legacy_users.db"
    connection = sqlite3.connect(db_path)
    try:
        connection.executescript(
            """
            CREATE TABLE users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username VARCHAR(32) NOT NULL UNIQUE,
                password_hash VARCHAR(256) NOT NULL,
                created_at DATETIME NOT NULL
            );
            """
        )
        connection.execute(
            "INSERT INTO users (id, username, password_hash, created_at) "
            "VALUES (1, 'old_1', ?, '2025-01-01 00:00:00')",
            (hash_password("legacy12345"),),
        )
        connection.execute(
            "INSERT INTO users (id, username, password_hash, created_at) "
            "VALUES (2, 'old_2', ?, '2025-01-02 00:00:00')",
            (hash_password("oldpass222"),),
        )
        connection.execute(
            "INSERT INTO users (id, username, password_hash, created_at) "
            "VALUES (3, 'old_3', ?, '2025-01-03 00:00:00')",
            (hash_password("oldpass333"),),
        )
        connection.commit()
    finally:
        connection.close()

    engine = create_engine_for_path(str(db_path))
    try:
        init_db(engine)
        init_db(engine)

        table_names = set(inspect(engine).get_table_names())
        assert "email_verification_codes" in table_names
        user_columns = {column["name"] for column in inspect(engine).get_columns("users")}
        assert {"email", "email_verified"} <= user_columns
        index_names = {index["name"] for index in inspect(engine).get_indexes("users")}
        assert "ix_users_email" in index_names

        with engine.connect() as db_connection:
            rows = db_connection.execute(
                text("SELECT id, username, email, email_verified FROM users ORDER BY id")
            ).all()
        assert [(row[0], row[1]) for row in rows] == [
            (1, "old_1"),
            (2, "old_2"),
            (3, "old_3"),
        ]
        assert all(row[2] is None for row in rows)
        assert all(row[3] == 0 for row in rows)

        monkeypatch.setenv("DB_PATH", str(db_path))
        monkeypatch.setenv("EMAIL_PROVIDER", "console")
        monkeypatch.setenv("CAPTCHA_PROVIDER", "none")
        auth_rate_limiter.reset()
        email_ip_rate_limiter.reset()
        clear_console_email_outbox()

        def _override_get_db():
            session = Session(bind=engine, autoflush=False, expire_on_commit=False)
            try:
                yield session
            finally:
                session.close()

        app.dependency_overrides[get_db] = _override_get_db
        test_client = TestClient(app)
        try:
            login = test_client.post(
                "/api/v1/auth/login",
                json={"username": "old_1", "password": "legacy12345"},
            )
            assert login.status_code == 200, login.text
            headers = {"Authorization": f"Bearer {login.json()['access_token']}"}

            blocked = test_client.post(
                "/api/v1/auth/change-password",
                headers=headers,
                json={
                    "old_password": "legacy12345",
                    "new_password": "newpass123",
                    "email_code": "123456",
                },
            )
            assert blocked.status_code == 400
            assert blocked.json()["detail"] == "请先在账号设置中绑定验证邮箱后再修改密码"

            send = test_client.post(
                "/api/v1/auth/email-code/send",
                headers=headers,
                json={"purpose": "bind_email", "email": "old_1@example.edu.cn"},
            )
            assert send.status_code == 200, send.text
            bind_code = get_latest_console_code("old_1@example.edu.cn", "bind_email")
            assert bind_code is not None

            bind = test_client.post(
                "/api/v1/auth/bind-email",
                headers=headers,
                json={
                    "email": "old_1@example.edu.cn",
                    "email_code": bind_code,
                    "password": "legacy12345",
                },
            )
            assert bind.status_code == 200, bind.text
            assert bind.json()["email"] == "old_1@example.edu.cn"
            assert bind.json()["email_verified"] is True

            with engine.connect() as db_connection:
                first_row = db_connection.execute(
                    text("SELECT email, email_verified FROM users WHERE id = 1")
                ).one()
                other_rows = db_connection.execute(
                    text(
                        "SELECT username, email, email_verified FROM users "
                        "WHERE id IN (2, 3) ORDER BY id"
                    )
                ).all()
            assert first_row[0] == "old_1@example.edu.cn"
            assert first_row[1] == 1
            assert [(row[0], row[1], row[2]) for row in other_rows] == [
                ("old_2", None, 0),
                ("old_3", None, 0),
            ]
        finally:
            test_client.close()
            app.dependency_overrides.pop(get_db, None)
    finally:
        engine.dispose()
