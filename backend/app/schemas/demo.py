"""演示数据接口的响应模型。"""

from __future__ import annotations

from pydantic import BaseModel


class DemoLoadResponse(BaseModel):
    """一键加载演示数据后的统计结果。"""

    transactions_created: int
    budgets_created: int
    split_groups_created: int
    split_bills_created: int


class DemoClearResponse(BaseModel):
    """清除演示数据后的统计结果。"""

    transactions_deleted: int
    split_groups_deleted: int
    split_bills_deleted: int
