"""演示数据服务：确定性地生成与清理当前用户的模拟账单、预算和宿舍分账。"""

from __future__ import annotations

import calendar
import hashlib
import json
import random
from datetime import date, datetime, timedelta, timezone

from sqlalchemy import delete, func, or_, select
from sqlalchemy.orm import Session

from app.db.models import Budget, SplitBill, SplitGroup, SplitItem, Transaction
from app.schemas.demo import DemoClearResponse, DemoLoadResponse

DEMO_SOURCE = "demo"
DEMO_SEED_BASE = 20261205
DEMO_MONTHS = 3
DEMO_MONTHLY_BUDGET_CENTS = 150_000
DEMO_GROUP_NAME = "308 宿舍合买"
DEMO_GROUP_MEMBERS = ["我", "张三", "李四", "王五"]

EXPENSE_CATEGORIES = (
    "食堂正餐",
    "外卖聚餐",
    "奶茶零食",
    "学习资料",
    "日用百货",
    "交通出行",
    "休闲娱乐",
    "其他支出",
)

CATEGORY_WEIGHTS = {
    "食堂正餐": 30,
    "外卖聚餐": 24,
    "奶茶零食": 22,
    "学习资料": 8,
    "日用百货": 8,
    "交通出行": 6,
    "休闲娱乐": 5,
    "其他支出": 3,
}

AMOUNT_RANGES = {
    "食堂正餐": (800, 2500),
    "外卖聚餐": (1800, 6800),
    "奶茶零食": (600, 2800),
    "学习资料": (1500, 12000),
    "日用百货": (900, 15000),
    "交通出行": (200, 3000),
    "休闲娱乐": (1500, 20000),
    "其他支出": (500, 5000),
}

MERCHANTS = {
    "食堂正餐": ["一食堂三楼", "二食堂麻辣香锅", "三食堂面馆", "教工食堂"],
    "外卖聚餐": ["美团外卖·黄焖鸡", "饿了么·麻辣烫", "美团外卖·烧烤", "饿了么·螺蛳粉"],
    "奶茶零食": ["蜜雪冰城", "茶百道", "瑞幸咖啡", "校园超市零食"],
    "学习资料": ["图书馆书店", "当当网", "打印店", "文具店"],
    "日用百货": ["校园超市", "屈臣氏", "沃尔玛", "名创优品"],
    "交通出行": ["地铁 3 号线", "公交", "滴滴出行", "共享单车"],
    "休闲娱乐": ["学校电影院", "体育馆羽毛球", "Steam", "KTV"],
    "其他支出": ["班级活动", "社团费", "校园卡补办", "杂项"],
}

ITEMS = {
    "食堂正餐": ["一荤两素套餐", "牛肉面", "麻辣香锅套餐", "鸡腿饭"],
    "外卖聚餐": ["黄焖鸡米饭", "烧烤拼盘", "麻辣烫", "螺蛳粉"],
    "奶茶零食": ["珍珠奶茶", "美式咖啡", "薯片", "冰淇淋"],
    "学习资料": ["专业课教材", "四六级真题", "打印讲义", "笔记本"],
    "日用百货": ["洗衣液", "抽纸", "牙膏", "衣架"],
    "交通出行": ["地铁票", "公交票", "打车费", "单车月卡"],
    "休闲娱乐": ["电影票", "羽毛球场地费", "游戏充值", "KTV 包间"],
    "其他支出": ["班费", "社团活动费", "复印费", "杂项支出"],
}


def _recent_months(reference_date: date, count: int = DEMO_MONTHS) -> list[tuple[int, int]]:
    """返回含 reference_date 当月在内的最近 count 个自然月，按时间升序。"""
    index = reference_date.year * 12 + (reference_date.month - 1)
    return [(value // 12, value % 12 + 1) for value in range(index - count + 1, index + 1)]


def _dedup_hash(user_id: int, index: int) -> str:
    """生成演示账单的确定性去重哈希。"""
    return hashlib.sha256(f"demo-{user_id}-{index}".encode("utf-8")).hexdigest()


def _category_plan(rng: random.Random, count: int) -> list[str]:
    """生成覆盖全部 8 个分类、且外卖/奶茶权重更高的支出分类序列。"""
    plan = list(EXPENSE_CATEGORIES)
    rng.shuffle(plan)
    if count > len(plan):
        weights = [CATEGORY_WEIGHTS[name] for name in EXPENSE_CATEGORIES]
        plan.extend(
            rng.choices(EXPENSE_CATEGORIES, weights=weights, k=count - len(plan))
        )
    rng.shuffle(plan)
    return plan[:count]


def _build_demo_transactions(
    rng: random.Random, user_id: int, reference_date: date
) -> list[Transaction]:
    """生成近 3 个自然月的确定性演示账单（含生活费收入、8 类支出与 2 笔大额异常）。"""
    months = _recent_months(reference_date)
    current_index = len(months) - 1
    previous_index = len(months) - 2
    entries: list[dict[str, object]] = []

    for position, (year, month) in enumerate(months):
        is_current = position == current_index
        max_day = (
            reference_date.day
            if is_current
            else calendar.monthrange(year, month)[1]
        )

        entries.append(
            {
                "occurred_at": datetime(year, month, 1, 8, 0, tzinfo=timezone.utc),
                "direction": "income",
                "amount_cents": 150_000,
                "merchant": "学校财务处",
                "item_desc": "当月生活费",
                "category": "生活费",
                "note": "演示数据：每月生活费",
            }
        )
        if position == 0:
            entries.append(
                {
                    "occurred_at": datetime(
                        year, month, min(10, max_day), 10, 30, tzinfo=timezone.utc
                    ),
                    "direction": "income",
                    "amount_cents": 200_000,
                    "merchant": "学校奖助中心",
                    "item_desc": "校级一等奖学金",
                    "category": "奖学金",
                    "note": "演示数据：奖学金",
                }
            )
        elif position == previous_index:
            entries.append(
                {
                    "occurred_at": datetime(
                        year, month, min(15, max_day), 19, 0, tzinfo=timezone.utc
                    ),
                    "direction": "income",
                    "amount_cents": 80_000,
                    "merchant": "校园兼职平台",
                    "item_desc": "周末家教兼职",
                    "category": "兼职收入",
                    "note": "演示数据：兼职收入",
                }
            )

        expense_start = len(entries)
        expense_count = rng.randint(31, 34)
        for category in _category_plan(rng, expense_count):
            day = rng.randint(1, max_day)
            entries.append(
                {
                    "occurred_at": datetime(
                        year,
                        month,
                        day,
                        rng.randint(7, 22),
                        rng.randint(0, 59),
                        rng.randint(0, 59),
                        tzinfo=timezone.utc,
                    ),
                    "direction": "expense",
                    "amount_cents": rng.randint(*AMOUNT_RANGES[category]),
                    "merchant": rng.choice(MERCHANTS[category]),
                    "item_desc": rng.choice(ITEMS[category]),
                    "category": category,
                    "note": "",
                }
            )
        expense_end = len(entries)

        if is_current:
            entries[expense_end - 1] = {
                "occurred_at": datetime(
                    year, month, max_day, 20, 30, tzinfo=timezone.utc
                ),
                "direction": "expense",
                "amount_cents": 69_900,
                "merchant": "京东",
                "item_desc": "索尼降噪蓝牙耳机",
                "category": "休闲娱乐",
                "note": "演示数据：当月大额异常消费",
            }
        elif position == previous_index:
            entries[expense_start] = {
                "occurred_at": datetime(
                    year, month, 12, 15, 0, tzinfo=timezone.utc
                ),
                "direction": "expense",
                "amount_cents": 45_900,
                "merchant": "当当网",
                "item_desc": "专业课教材与参考书套装",
                "category": "学习资料",
                "note": "演示数据：上月大额异常消费",
            }

    transactions: list[Transaction] = []
    for index, entry in enumerate(entries):
        transactions.append(
            Transaction(
                user_id=user_id,
                occurred_at=entry["occurred_at"],
                direction=entry["direction"],
                amount_cents=entry["amount_cents"],
                merchant=entry["merchant"],
                item_desc=entry["item_desc"],
                category=entry["category"],
                note=entry["note"],
                source=DEMO_SOURCE,
                dedup_hash=_dedup_hash(user_id, index),
                is_demo=True,
            )
        )
    return transactions


def _ensure_demo_budgets(
    db: Session, user_id: int, months: list[tuple[int, int]]
) -> int:
    """仅为尚未配置预算的月份插入默认预算，返回实际新增条数。"""
    year_months = [f"{year:04d}-{month:02d}" for year, month in months]
    existing = set(
        db.scalars(
            select(Budget.year_month).where(
                Budget.user_id == user_id,
                Budget.year_month.in_(year_months),
            )
        ).all()
    )
    created = 0
    for year_month in year_months:
        if year_month in existing:
            continue
        db.add(
            Budget(
                user_id=user_id,
                year_month=year_month,
                limit_cents=DEMO_MONTHLY_BUDGET_CENTS,
            )
        )
        created += 1
    return created


def _add_demo_splits(
    db: Session, user_id: int, reference_date: date
) -> tuple[int, int]:
    """创建 1 个宿舍分账组与 3 笔由不同成员垫付的分账单，返回 (组数, 账单数)。"""
    group = SplitGroup(
        user_id=user_id,
        name=DEMO_GROUP_NAME,
        members_json=json.dumps(DEMO_GROUP_MEMBERS, ensure_ascii=False),
        is_demo=True,
    )
    db.add(group)
    db.flush()

    shared = DEMO_GROUP_MEMBERS
    bill_specs = [
        (
            "宿舍周五火锅聚餐",
            "我",
            2,
            0,
            [
                ("鸳鸯锅底", 1, 3_800, shared),
                ("精品肥牛卷", 2, 5_800, shared),
                ("冰镇酸梅汤", 2, 1_200, ["我", "张三"]),
                ("土豆片", 1, 900, shared),
            ],
        ),
        (
            "宿舍日用品超市采购",
            "张三",
            5,
            0,
            [
                ("抽纸（3 提）", 3, 4_500, shared),
                ("洗衣液 2kg", 1, 3_290, shared),
                ("垃圾袋 100 只", 1, 1_590, shared),
            ],
        ),
        (
            "周末美团外卖拼单",
            "李四",
            9,
            -1_500,
            [
                ("麻辣香锅（大份）", 1, 6_800, shared),
                ("米饭", 4, 1_200, shared),
                ("可乐", 2, 800, ["李四", "王五"]),
                ("配送打包费", 1, 300, shared),
            ],
        ),
    ]

    for title, payer_name, days_ago, extra_fee_cents, items in bill_specs:
        total_cents = sum(price_cents for _, _, price_cents, _ in items) + extra_fee_cents
        bill = SplitBill(
            user_id=user_id,
            group_id=group.id,
            title=title,
            bill_date=reference_date - timedelta(days=days_ago),
            payer_name=payer_name,
            extra_fee_cents=extra_fee_cents,
            total_cents=total_cents,
            is_settled=False,
            is_demo=True,
        )
        db.add(bill)
        db.flush()
        for name, quantity, price_cents, participants in items:
            db.add(
                SplitItem(
                    bill_id=bill.id,
                    name=name,
                    quantity=quantity,
                    price_cents=price_cents,
                    participants_json=json.dumps(
                        list(participants), ensure_ascii=False
                    ),
                )
            )

    return 1, len(bill_specs)


def clear_demo_data(db: Session, user_id: int) -> DemoClearResponse:
    """仅清理当前用户的演示数据，保留真实账单、真实分账组与全部预算。"""
    transaction_filter = (
        Transaction.user_id == user_id,
        Transaction.is_demo.is_(True),
    )
    transactions_deleted = int(
        db.scalar(
            select(func.count()).select_from(Transaction).where(*transaction_filter)
        )
        or 0
    )
    if transactions_deleted:
        db.execute(
            delete(Transaction)
            .where(*transaction_filter)
            .execution_options(synchronize_session=False)
        )

    demo_group_ids = select(SplitGroup.id).where(
        SplitGroup.user_id == user_id,
        SplitGroup.is_demo.is_(True),
    )
    split_groups_deleted = int(
        db.scalar(
            select(func.count()).select_from(SplitGroup).where(
                SplitGroup.user_id == user_id,
                SplitGroup.is_demo.is_(True),
            )
        )
        or 0
    )
    split_bills_deleted = int(
        db.scalar(
            select(func.count()).select_from(SplitBill).where(
                SplitBill.user_id == user_id,
                or_(
                    SplitBill.is_demo.is_(True),
                    SplitBill.group_id.in_(demo_group_ids),
                ),
            )
        )
        or 0
    )

    if split_groups_deleted:
        db.execute(
            delete(SplitGroup)
            .where(
                SplitGroup.user_id == user_id,
                SplitGroup.is_demo.is_(True),
            )
            .execution_options(synchronize_session=False)
        )
    db.execute(
        delete(SplitBill)
        .where(
            SplitBill.user_id == user_id,
            SplitBill.is_demo.is_(True),
        )
        .execution_options(synchronize_session=False)
    )
    db.commit()
    # 批量删除绕过了 ORM 身份映射；清空会话可避免 SQLite 复用主键时
    # 旧实例与新实例冲突（SAWarning），也保证后续查询拿到最新数据。
    db.expunge_all()

    return DemoClearResponse(
        transactions_deleted=transactions_deleted,
        split_groups_deleted=split_groups_deleted,
        split_bills_deleted=split_bills_deleted,
    )


def load_demo_data(
    db: Session, user_id: int, reference_date: date | None = None
) -> DemoLoadResponse:
    """以幂等方式生成近 3 个自然月的演示数据（重复调用会先清理再重建）。"""
    if reference_date is None:
        reference_date = datetime.now(timezone.utc).date()

    clear_demo_data(db, user_id)

    rng = random.Random(DEMO_SEED_BASE + user_id)
    transactions = _build_demo_transactions(rng, user_id, reference_date)
    db.add_all(transactions)

    months = _recent_months(reference_date)
    budgets_created = _ensure_demo_budgets(db, user_id, months)
    split_groups_created, split_bills_created = _add_demo_splits(
        db, user_id, reference_date
    )

    try:
        db.commit()
    except Exception:
        db.rollback()
        raise

    return DemoLoadResponse(
        transactions_created=len(transactions),
        budgets_created=budgets_created,
        split_groups_created=split_groups_created,
        split_bills_created=split_bills_created,
    )
