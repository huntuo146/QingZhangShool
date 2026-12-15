"""v3 无损迁移验收测试：历史 SQLite 表自动补齐新列且保留原数据。"""

from __future__ import annotations

import sqlite3
from pathlib import Path

from sqlalchemy import inspect, text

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
