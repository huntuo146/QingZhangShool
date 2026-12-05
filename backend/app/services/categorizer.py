"""混合智能分类器：个人商户规则 > 校园关键词词典 > 机器学习兜底。"""

from __future__ import annotations

import threading
from typing import Any

EXPENSE_CATEGORIES: tuple[str, ...] = (
    "食堂正餐",
    "外卖聚餐",
    "奶茶零食",
    "学习资料",
    "日用百货",
    "交通出行",
    "休闲娱乐",
    "其他支出",
)

INCOME_CATEGORIES: tuple[str, ...] = (
    "生活费",
    "奖学金",
    "兼职收入",
    "其他收入",
)

DEFAULT_EXPENSE_CATEGORY = "其他支出"
DEFAULT_INCOME_CATEGORY = "生活费"

# 关键词均为小写，匹配时对「商户 + 商品说明」整体做不区分大小写的包含判断。
EXPENSE_KEYWORDS: dict[str, tuple[str, ...]] = {
    "食堂正餐": ("食堂", "教工餐厅", "一食堂", "二食堂"),
    "外卖聚餐": ("美团", "饿了么", "外卖", "火锅", "烧烤", "麻辣烫", "螺蛳粉", "聚餐"),
    "奶茶零食": (
        "蜜雪", "瑞幸", "茶百道", "霸王茶姬", "喜茶", "奶茶", "咖啡", "零食", "冰淇淋", "薯片",
    ),
    "学习资料": ("打印", "复印", "书店", "当当", "文具", "教材", "考研", "四六级", "知网"),
    "日用百货": ("超市", "屈臣氏", "沃尔玛", "名创", "洗衣液", "抽纸", "牙膏", "日用"),
    "交通出行": ("地铁", "公交", "滴滴", "哈啰", "单车", "高铁", "12306", "打车", "出行"),
    "休闲娱乐": ("电影", "steam", "ktv", "羽毛球", "体育馆", "游戏", "演出", "耳机", "演唱会"),
}

INCOME_KEYWORDS: dict[str, tuple[str, ...]] = {
    "奖学金": ("奖学金", "助学金"),
    "兼职收入": ("兼职", "家教", "实习", "稿费", "工资"),
    "生活费": ("生活费", "父母", "零花钱"),
}

# 约 80 条中文校园消费标注语料，用于 TF-IDF + 逻辑回归兜底模型。
_TRAINING_CORPUS: tuple[tuple[str, str], ...] = (
    ("一食堂 一荤两素套餐", "食堂正餐"),
    ("二食堂 麻辣香锅", "食堂正餐"),
    ("三食堂 牛肉面", "食堂正餐"),
    ("教工餐厅 小炒黄牛肉", "食堂正餐"),
    ("学校食堂 早餐包子豆浆", "食堂正餐"),
    ("食堂 盖浇饭", "食堂正餐"),
    ("食堂 米饭套餐", "食堂正餐"),
    ("食堂 砂锅米线", "食堂正餐"),
    ("食堂 糖醋里脊", "食堂正餐"),
    ("食堂 番茄鸡蛋面", "食堂正餐"),
    ("美团外卖 黄焖鸡米饭", "外卖聚餐"),
    ("饿了么 麻辣烫", "外卖聚餐"),
    ("美团 烧烤拼盘", "外卖聚餐"),
    ("外卖 螺蛳粉", "外卖聚餐"),
    ("宿舍聚餐 火锅", "外卖聚餐"),
    ("美团外卖 炸鸡", "外卖聚餐"),
    ("饿了么 炸串", "外卖聚餐"),
    ("外卖 冒菜", "外卖聚餐"),
    ("周末聚餐 烤肉", "外卖聚餐"),
    ("外卖 寿司", "外卖聚餐"),
    ("蜜雪冰城 珍珠奶茶", "奶茶零食"),
    ("瑞幸咖啡 生椰拿铁", "奶茶零食"),
    ("茶百道 杨枝甘露", "奶茶零食"),
    ("霸王茶姬 伯牙绝弦", "奶茶零食"),
    ("喜茶 多肉葡萄", "奶茶零食"),
    ("校园超市 薯片", "奶茶零食"),
    ("便利店 冰淇淋", "奶茶零食"),
    ("奶茶 芋泥波波", "奶茶零食"),
    ("咖啡 美式", "奶茶零食"),
    ("零食 辣条", "奶茶零食"),
    ("打印店 打印讲义", "学习资料"),
    ("复印店 复印资料", "学习资料"),
    ("图书馆书店 专业课教材", "学习资料"),
    ("当当网 考研资料", "学习资料"),
    ("文具店 笔记本", "学习资料"),
    ("四六级真题", "学习资料"),
    ("知网 论文下载", "学习资料"),
    ("教材 高等数学", "学习资料"),
    ("学习资料 参考书", "学习资料"),
    ("打印 论文装订", "学习资料"),
    ("校园超市 洗衣液", "日用百货"),
    ("屈臣氏 洗发水", "日用百货"),
    ("沃尔玛 抽纸", "日用百货"),
    ("名创优品 牙膏", "日用百货"),
    ("超市 垃圾袋", "日用百货"),
    ("日用 衣架", "日用百货"),
    ("超市 沐浴露", "日用百货"),
    ("便利店 雨伞", "日用百货"),
    ("日用品 脸盆", "日用百货"),
    ("超市 纸巾", "日用百货"),
    ("地铁 通勤", "交通出行"),
    ("公交 车费", "交通出行"),
    ("滴滴出行 打车", "交通出行"),
    ("哈啰单车 月卡", "交通出行"),
    ("高铁票 回家", "交通出行"),
    ("12306 火车票", "交通出行"),
    ("打车 机场", "交通出行"),
    ("共享单车 骑行", "交通出行"),
    ("出行 地铁票", "交通出行"),
    ("公交卡 充值", "交通出行"),
    ("学校电影院 电影票", "休闲娱乐"),
    ("Steam 游戏充值", "休闲娱乐"),
    ("KTV 包间", "休闲娱乐"),
    ("体育馆 羽毛球", "休闲娱乐"),
    ("游戏 点卡", "休闲娱乐"),
    ("演出 门票", "休闲娱乐"),
    ("耳机 蓝牙耳机", "休闲娱乐"),
    ("演唱会 门票", "休闲娱乐"),
    ("电影院 爆米花套餐", "休闲娱乐"),
    ("桌游 聚会", "休闲娱乐"),
    ("班级活动 班费", "其他支出"),
    ("社团 会费", "其他支出"),
    ("校园卡 补办", "其他支出"),
    ("快递 代取", "其他支出"),
    ("打印 照片", "其他支出"),
    ("理发 剪发", "其他支出"),
    ("医院 挂号", "其他支出"),
    ("药店 感冒药", "其他支出"),
    ("杂项 支出", "其他支出"),
    ("捐赠 爱心捐款", "其他支出"),
)


def _fit_pipeline(samples: list[tuple[str, str]]) -> Any:
    """构建并拟合 TF-IDF + 逻辑回归管道（按需导入 sklearn）。"""
    from sklearn.feature_extraction.text import TfidfVectorizer
    from sklearn.linear_model import LogisticRegression
    from sklearn.pipeline import Pipeline

    texts = [text for text, _ in samples]
    labels = [category for _, category in samples]
    pipeline = Pipeline(
        [
            ("tfidf", TfidfVectorizer(analyzer="char_wb", ngram_range=(1, 2))),
            ("clf", LogisticRegression(max_iter=500)),
        ]
    )
    pipeline.fit(texts, labels)
    return pipeline


class HybridCategorizer:
    """严格三级优先级的混合分类器。"""

    def __init__(self) -> None:
        self._base_pipeline: Any | None = None
        self._base_lock = threading.Lock()
        self._history_key: tuple[tuple[str, str], ...] | None = None
        self._history_pipeline: Any | None = None
        self._history_lock = threading.Lock()

    def predict(
        self,
        merchant: str,
        item_desc: str,
        direction: str,
        user_rules: dict[str, str] | None = None,
        user_history: list[tuple[str, str]] | None = None,
    ) -> str:
        """返回预测分类：个人规则 > 关键词 > 机器学习（仅支出）。"""
        merchant_text = (merchant or "").strip()
        item_text = (item_desc or "").strip()
        normalized_direction = "income" if direction == "income" else "expense"

        if user_rules:
            matched = self._match_user_rules(user_rules, merchant_text, item_text)
            if matched:
                return matched

        combined = f"{merchant_text} {item_text}".strip()
        lowered = combined.lower()

        if normalized_direction == "income":
            if not combined:
                return DEFAULT_INCOME_CATEGORY
            for category, keywords in INCOME_KEYWORDS.items():
                if any(keyword in lowered for keyword in keywords):
                    return category
            return "其他收入"

        for category, keywords in EXPENSE_KEYWORDS.items():
            if any(keyword in lowered for keyword in keywords):
                return category

        if not combined:
            return DEFAULT_EXPENSE_CATEGORY

        try:
            pipeline = self._get_pipeline(user_history)
            return str(pipeline.predict([combined])[0])
        except Exception:
            return DEFAULT_EXPENSE_CATEGORY

    @staticmethod
    def _match_user_rules(
        user_rules: dict[str, str], merchant: str, item_desc: str
    ) -> str | None:
        merchant_lower = merchant.lower()
        if merchant_lower:
            for pattern, category in user_rules.items():
                cleaned_pattern = (pattern or '').strip().lower()
                if cleaned_pattern and cleaned_pattern == merchant_lower and category:
                    return category

        combined = f"{merchant} {item_desc}".lower()
        for pattern in sorted(user_rules, key=lambda item: len(item), reverse=True):
            cleaned_pattern = (pattern or '').strip().lower()
            category = user_rules[pattern]
            if cleaned_pattern and category and cleaned_pattern in combined:
                return category
        return None

    def _get_pipeline(self, user_history: list[tuple[str, str]] | None) -> Any:
        history_samples = [
            (str(text).strip(), str(category).strip())
            for text, category in (user_history or [])
            if str(text).strip() and str(category).strip()
        ]
        if history_samples:
            key = tuple(history_samples)
            with self._history_lock:
                if key == self._history_key and self._history_pipeline is not None:
                    return self._history_pipeline
                pipeline = _fit_pipeline(list(_TRAINING_CORPUS) + history_samples)
                self._history_key = key
                self._history_pipeline = pipeline
                return pipeline

        if self._base_pipeline is None:
            with self._base_lock:
                if self._base_pipeline is None:
                    self._base_pipeline = _fit_pipeline(list(_TRAINING_CORPUS))
        return self._base_pipeline
