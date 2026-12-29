#!/usr/bin/env python3
"""生成轻账校园全部 8 套 Android res/values*/strings.xml 资源文件。

保证：
- 严格的 Android XML 转义（& < > ' " 以及换行 \\n）
- 港澳繁中（zh-HK / zh-MO）与台湾繁中（zh-TW）独立地区惯用词
- 英 / 日 / 西 / 德符合移动端消费应用习惯，底栏与按钮词条简短防溢出
"""

from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES_DIR = ROOT / "android" / "app" / "src" / "main" / "res"

LOCALE_DIRS: dict[str, str] = {
    "zh-CN": "values",
    "zh-HK": "values-zh-rHK",
    "zh-MO": "values-zh-rMO",
    "zh-TW": "values-zh-rTW",
    "en": "values-en",
    "ja": "values-ja",
    "es": "values-es",
    "de": "values-de",
}

# 每个 key 映射: (zh-CN, zh-HK, zh-MO, zh-TW, en, ja, es, de)
# 注：若 zh-MO 与 zh-HK 完全相同，可用 None 占位，生成器自动复用 zh-HK。
ENTRIES: dict[str, tuple[str, str, str | None, str, str, str, str, str]] = {
    # ==================== 应用标识与通用按钮 ====================
    "app_name": (
        "轻账校园", "輕賬校園", None, "輕帳校園",
        "CampusLedger", "CampusLedger", "CampusLedger", "CampusLedger",
    ),
    "app_name_en": (
        "CampusLedger", "CampusLedger", None, "CampusLedger",
        "CampusLedger", "CampusLedger", "CampusLedger", "CampusLedger",
    ),
    "app_slogan": (
        "每一笔都清楚，月底不慌", "每一筆都清楚，月底唔慌", None, "每一筆都清楚，月底不慌",
        "Every expense clear, stress-free every month",
        "毎回の支出をクリアに、月末も安心",
        "Cada gasto claro, fin de mes sin estrés",
        "Jede Ausgabe klar, entspannt am Monatsende",
    ),
    "default_server_url_label": (
        "当前服务器地址", "目前伺服器地址", None, "目前伺服器網址",
        "Server URL", "サーバーURL", "URL del servidor", "Server-URL",
    ),
    "health_check": (
        "连通测试", "連線測試", None, "連線測試",
        "Test Connection", "接続テスト", "Probar conexión", "Verbindung testen",
    ),
    "health_check_ok": (
        "连接正常", "連線正常", None, "連線正常",
        "Connected", "接続正常", "Conectado", "Verbunden",
    ),
    "health_check_failed": (
        "连接失败", "連線失敗", None, "連線失敗",
        "Connection failed", "接続失敗", "Error de conexión", "Verbindung fehlgeschlagen",
    ),
    "loading": (
        "加载中…", "載入中…", None, "載入中…",
        "Loading…", "読み込み中…", "Cargando…", "Wird geladen…",
    ),
    "retry": (
        "重试", "重試", None, "重試",
        "Retry", "再試行", "Reintentar", "Erneut",
    ),
    "common_cancel": (
        "取消", "取消", None, "取消",
        "Cancel", "キャンセル", "Cancelar", "Abbrechen",
    ),
    "common_confirm": (
        "确定", "確定", None, "確定",
        "Confirm", "確定", "Confirmar", "Bestätigen",
    ),
    "common_save": (
        "保存", "儲存", None, "儲存",
        "Save", "保存", "Guardar", "Speichern",
    ),
    "common_delete": (
        "删除", "刪除", None, "刪除",
        "Delete", "削除", "Eliminar", "Löschen",
    ),
    "common_close": (
        "关闭", "關閉", None, "關閉",
        "Close", "閉じる", "Cerrar", "Schließen",
    ),
    "common_done": (
        "完成", "完成", None, "完成",
        "Done", "完了", "Listo", "Fertig",
    ),
    "common_back": (
        "返回", "返回", None, "返回",
        "Back", "戻る", "Volver", "Zurück",
    ),
    "common_got_it": (
        "我知道了", "我知道了", None, "我知道了",
        "Got it", "わかりました", "Entendido", "Verstanden",
    ),
    "common_all": (
        "全部", "全部", None, "全部",
        "All", "すべて", "Todo", "Alle",
    ),
    "common_expense": (
        "支出", "支出", None, "支出",
        "Expense", "支出", "Gasto", "Ausgabe",
    ),
    "common_income": (
        "收入", "收入", None, "收入",
        "Income", "収入", "Ingreso", "Einnahme",
    ),
    "common_search": (
        "搜索", "搜尋", None, "搜尋",
        "Search", "検索", "Buscar", "Suchen",
    ),
    "common_clear": (
        "清除", "清除", None, "清除",
        "Clear", "クリア", "Limpiar", "Leeren",
    ),
    "common_edit": (
        "编辑", "編輯", None, "編輯",
        "Edit", "編集", "Editar", "Bearbeiten",
    ),
    "common_enabled": (
        "已开启", "已開啟", None, "已開啟",
        "Enabled", "オン", "Activado", "Aktiv",
    ),
    "common_disabled": (
        "未开启", "未開啟", None, "未開啟",
        "Off", "オフ", "Desactivado", "Aus",
    ),
    "common_not_set": (
        "未设置", "未設定", None, "未設定",
        "Not set", "未設定", "Sin definir", "Nicht festgelegt",
    ),
    "common_undo": (
        "撤销", "復原", None, "復原",
        "Undo", "元に戻す", "Deshacer", "Rückgängig",
    ),
    "common_copy": (
        "复制", "複製", None, "複製",
        "Copy", "コピー", "Copiar", "Kopieren",
    ),
    "common_copied": (
        "已复制到剪贴板", "已複製到剪貼簿", None, "已複製到剪貼簿",
        "Copied to clipboard", "クリップボードにコピーしました", "Copiado al portapapeles", "In Zwischenablage kopiert",
    ),

    # ==================== 桌面小组件 ====================
    "widget_description": (
        "轻账校园桌面小组件：查看本月消费与预算剩余，并一键记一笔或拍小票",
        "輕賬校園桌面小工具：查看本月消費與預算剩餘，一鍵記一筆或拍收據",
        None,
        "輕帳校園桌面小工具：查看本月消費與預算剩餘，一鍵記一筆或拍收據",
        "CampusLedger widget: view monthly spending, remaining budget, and quick-add bills",
        "CampusLedger ウィジェット：今月の支出と予算残高を確認し、すぐ記帳",
        "Widget CampusLedger: consulta gastos del mes, presupuesto y añade rápido",
        "CampusLedger-Widget: Monatsausgaben, Restbudget und Schnelleingabe",
    ),
    "widget_title_default": (
        "本月消费概览", "本月消費概覽", None, "本月消費概覽",
        "Monthly Overview", "今月の支出概要", "Resumen mensual", "Monatsübersicht",
    ),
    "widget_month_title_fmt": (
        "%1$d月消费概览", "%1$d月消費概覽", None, "%1$d月消費概覽",
        "Month %1$d Overview", "%1$d月の支出概要", "Resumen mes %1$d", "Übersicht Monat %1$d",
    ),
    "widget_expense_label": (
        "本月已花", "本月已花", None, "本月已花",
        "Spent", "支出", "Gastado", "Ausgaben",
    ),
    "widget_remaining_label": (
        "预算剩余", "預算剩餘", None, "預算剩餘",
        "Remaining", "予算残高", "Restante", "Verbleibend",
    ),
    "widget_overspent_label": (
        "预算超支", "預算超支", None, "預算超支",
        "Overspent", "予算超過", "Excedido", "Überschritten",
    ),
    "widget_daily_label": (
        "日均可花", "日均可花", None, "日均可花",
        "Daily left", "1日あたり", "Diario", "Pro Tag",
    ),
    "widget_budget_prefix": (
        "月预算", "月預算", None, "月預算",
        "Budget", "予算", "Presup.", "Budget",
    ),
    "widget_add_bill": (
        "+ 记一笔", "+ 記一筆", None, "+ 記一筆",
        "+ Add", "+ 記帳", "+ Añadir", "+ Neu",
    ),
    "widget_ocr_split": (
        "拍小票", "拍收據", None, "拍收據",
        "Scan", "撮影", "Recibo", "Scannen",
    ),
    "widget_no_budget": (
        "未设月预算", "未設月預算", None, "未設月預算",
        "No budget", "予算未設定", "Sin límite", "Kein Budget",
    ),

    # ==================== 主导航（简短防溢出） ====================
    "tab_dashboard": (
        "洞察", "洞察", None, "洞察",
        "Insights", "分析", "Resumen", "Übersicht",
    ),
    "tab_bills": (
        "账单", "賬單", None, "帳單",
        "Bills", "明細", "Gastos", "Belege",
    ),
    "tab_splits": (
        "分账", "分賬", None, "分帳",
        "Splits", "割り勘", "Dividir", "Teilen",
    ),
    "tab_settings": (
        "设置", "設定", None, "設定",
        "Settings", "設定", "Ajustes", "Mehr",
    ),
    "nav_brand_subtitle": (
        "校园智能记账", "校園智能記賬", None, "校園智慧記帳",
        "Smart Campus Ledger", "学生向けスマート家計簿", "Finanzas universitarias", "Campus-Haushaltsbuch",
    ),
    "nav_all_permissions_granted": (
        "已获得全部所需权限", "已獲得全部所需權限", None, "已取得全部所需權限",
        "All required permissions granted", "必要な権限がすべて許可されました", "Todos los permisos concedidos", "Alle erforderlichen Rechte erteilt",
    ),
    "nav_session_expired": (
        "登录已过期，请重新登录", "登入已過期，請重新登入", None, "登入已過期，請重新登入",
        "Session expired. Please sign in again.", "ログイン期限が切れました。再度ログインしてください。", "Sesión expirada. Inicia sesión de nuevo.", "Sitzung abgelaufen. Bitte neu anmelden.",
    ),
    "nav_logged_out": (
        "已退出登录", "已登出賬號", None, "已登出帳號",
        "Signed out", "ログアウトしました", "Sesión cerrada", "Abgemeldet",
    ),

    # ==================== 首次启动语言与货币选择器 ====================
    "onboarding_lang_title": (
        "选择语言与地区", "選擇語言與地區", None, "選擇語言與地區",
        "Choose Language & Region", "言語と地域を選択", "Elige idioma y región", "Sprache & Region wählen",
    ),
    "onboarding_lang_subtitle": (
        "将自动匹配当地默认货币，后续随时可在「设置」更改语言或货币",
        "將自動匹配當地預設貨幣，日後隨時可在「設定」更改語言或貨幣",
        None,
        "將自動對應當地預設貨幣，後續隨時可在「設定」更改語言或貨幣",
        "Your default currency matches your region and can be changed anytime in Settings",
        "地域に応じた通貨が自動設定されます。設定画面からいつでも変更できます",
        "La moneda predeterminada se ajusta a tu región y puedes cambiarla en Ajustes",
        "Die Standardwährung passt sich an und lässt sich jederzeit in den Einstellungen ändern",
    ),
    "onboarding_lang_continue": (
        "继续", "繼續", None, "繼續",
        "Continue", "次へ進む", "Continuar", "Weiter",
    ),
    "onboarding_default_currency_badge": (
        "默认 %1$s", "預設 %1$s", None, "預設 %1$s",
        "Default %1$s", "既定 %1$s", "Base %1$s", "Standard %1$s",
    ),
    "picker_lang_title": (
        "选择界面语言", "選擇介面語言", None, "選擇介面語言",
        "App Language", "アプリ言語", "Idioma de la app", "App-Sprache",
    ),
    "picker_currency_title": (
        "选择货币", "選擇貨幣", None, "選擇貨幣",
        "Select Currency", "通貨を選択", "Seleccionar moneda", "Währung wählen",
    ),
    "picker_currency_search_hint": (
        "搜索货币代码、符号或国家/地区…", "搜尋貨幣代碼、符號或國家/地區…", None, "搜尋貨幣代碼、符號或國家/地區…",
        "Search code, symbol, or country…", "通貨コード・記号・国名で検索…", "Buscar código, símbolo o país…", "Code, Symbol oder Land suchen…",
    ),
    "picker_currency_group_common": (
        "常用货币", "常用貨幣", None, "常用貨幣",
        "Common Currencies", "よく使う通貨", "Monedas frecuentes", "Häufige Währungen",
    ),
    "picker_currency_group_more": (
        "更多国家与地区", "更多國家與地區", None, "更多國家與地區",
        "More Countries & Regions", "その他の国・地域", "Más países y regiones", "Weitere Länder & Regionen",
    ),
    "picker_currency_empty": (
        "未找到匹配的货币", "找不到符合的貨幣", None, "找不到符合的貨幣",
        "No matching currency", "該当する通貨が見つかりません", "No se encontraron monedas", "Keine passende Währung",
    ),
    "currency_follow_default_title": (
        "跟随默认货币", "跟隨預設貨幣", None, "跟隨預設貨幣",
        "Follow Default Currency", "既定の通貨に従う", "Usar moneda predeterminada", "Standardwährung verwenden",
    ),
    "currency_follow_default_subtitle": (
        "当前默认：%1$s（%2$s），在设置改币种时同步更新",
        "目前預設：%1$s（%2$s），在設定改幣種時同步更新",
        None,
        "目前預設：%1$s（%2$s），在設定改幣別時同步更新",
        "Current default: %1$s (%2$s); updates when default changes",
        "現在の既定：%1$s（%2$s）。設定変更時に連動",
        "Actual: %1$s (%2$s); cambia con el ajuste global",
        "Aktuell: %1$s (%2$s); folgt der Standardwährung",
    ),
    "currency_decimals_zero": (
        "整数", "整數", None, "整數",
        "Whole", "整数", "Entero", "Ganz",
    ),
    "settings_lang_synced_currency": (
        "已切换为 %1$s，默认货币同步为 %2$s",
        "已切換為 %1$s，預設貨幣同步為 %2$s",
        None,
        "已切換為 %1$s，預設貨幣同步為 %2$s",
        "Switched to %1$s; default currency set to %2$s",
        "%1$sに切り替え、既定通貨を%2$sに設定しました",
        "Idioma cambiado a %1$s; moneda base %2$s",
        "Sprache: %1$s; Standardwährung: %2$s",
    ),
    "settings_lang_keep_currency": (
        "保留 %1$s", "保留 %1$s", None, "保留 %1$s",
        "Keep %1$s", "%1$sを維持", "Mantener %1$s", "%1$s behalten",
    ),
    "settings_lang_kept_custom": (
        "已切换为 %1$s（保留自定义货币 %2$s）",
        "已切換為 %1$s（保留自訂貨幣 %2$s）",
        None,
        "已切換為 %1$s（保留自訂貨幣 %2$s）",
        "Switched to %1$s (kept currency %2$s)",
        "%1$sに切り替えました（通貨%2$sを維持）",
        "Cambiado a %1$s (moneda %2$s conservada)",
        "Sprache: %1$s (Währung %2$s beibehalten)",
    ),
    "settings_currency_updated": (
        "默认货币已设为 %1$s（%2$s）",
        "預設貨幣已設為 %1$s（%2$s）",
        None,
        "預設貨幣已設為 %1$s（%2$s）",
        "Default currency set to %1$s (%2$s)",
        "既定通貨を %1$s（%2$s）に設定しました",
        "Moneda predeterminada: %1$s (%2$s)",
        "Standardwährung: %1$s (%2$s)",
    ),

    # ==================== 24 国/地区货币名称 ====================
    "currency_name_cny": ("人民币", "人民幣", None, "人民幣", "Chinese Yuan", "人民元", "Yuan chino", "Chinesischer Yuan"),
    "currency_name_hkd": ("港币", "港幣", None, "港幣", "Hong Kong Dollar", "香港ドル", "Dólar de Hong Kong", "Hongkong-Dollar"),
    "currency_name_mop": ("澳门元", "澳門元", None, "澳門幣", "Macanese Pataca", "マカオ・パタカ", "Pataca de Macao", "Macau-Pataca"),
    "currency_name_twd": ("新台币", "新台幣", None, "新台幣", "New Taiwan Dollar", "新台湾ドル", "Nuevo dólar taiwanés", "Neuer Taiwan-Dollar"),
    "currency_name_usd": ("美元", "美元", None, "美元", "US Dollar", "米ドル", "Dólar estadounidense", "US-Dollar"),
    "currency_name_eur": ("欧元", "歐元", None, "歐元", "Euro", "ユーロ", "Euro", "Euro"),
    "currency_name_jpy": ("日元", "日圓", None, "日圓", "Japanese Yen", "日本円", "Yen japonés", "Japanischer Yen"),
    "currency_name_gbp": ("英镑", "英鎊", None, "英鎊", "British Pound", "英ポンド", "Libra esterlina", "Britisches Pfund"),
    "currency_name_krw": ("韩元", "韓元", None, "韓元", "South Korean Won", "韓国ウォン", "Won surcoreano", "Südkoreanischer Won"),
    "currency_name_sgd": ("新加坡元", "新加坡元", None, "新加坡幣", "Singapore Dollar", "シンガポールドル", "Dólar de Singapur", "Singapur-Dollar"),
    "currency_name_aud": ("澳大利亚元", "澳元", None, "澳幣", "Australian Dollar", "豪ドル", "Dólar australiano", "Australischer Dollar"),
    "currency_name_cad": ("加拿大元", "加元", None, "加幣", "Canadian Dollar", "カナダドル", "Dólar canadiense", "Kanadischer Dollar"),
    "currency_name_chf": ("瑞士法郎", "瑞士法郎", None, "瑞士法郎", "Swiss Franc", "スイスフラン", "Franco suizo", "Schweizer Franken"),
    "currency_name_nzd": ("新西兰元", "紐西蘭元", None, "紐西蘭幣", "New Zealand Dollar", "ニュージーランドドル", "Dólar neozelandés", "Neuseeland-Dollar"),
    "currency_name_myr": ("马来西亚林吉特", "馬來西亞令吉", None, "馬來西亞令吉", "Malaysian Ringgit", "マレーシアリンギット", "Ringgit malayo", "Malaysischer Ringgit"),
    "currency_name_thb": ("泰铢", "泰銖", None, "泰銖", "Thai Baht", "タイバーツ", "Baht tailandés", "Thailändischer Baht"),
    "currency_name_vnd": ("越南盾", "越南盾", None, "越南盾", "Vietnamese Dong", "ベトナムドン", "Dong vietnamita", "Vietnamesischer Dong"),
    "currency_name_idr": ("印尼盾", "印尼盾", None, "印尼盾", "Indonesian Rupiah", "インドネシアルピア", "Rupia indonesia", "Indonesische Rupiah"),
    "currency_name_php": ("菲律宾比索", "菲律賓披索", None, "菲律賓披索", "Philippine Peso", "フィリピンペソ", "Peso filipino", "Philippinischer Peso"),
    "currency_name_inr": ("印度卢比", "印度盧比", None, "印度盧比", "Indian Rupee", "インドルピー", "Rupia india", "Indische Rupie"),
    "currency_name_rub": ("俄罗斯卢布", "俄羅斯盧布", None, "俄羅斯盧布", "Russian Ruble", "ロシアルーブル", "Rublo ruso", "Russischer Rubel"),
    "currency_name_mxn": ("墨西哥比索", "墨西哥披索", None, "墨西哥披索", "Mexican Peso", "メキシコペソ", "Peso mexicano", "Mexikanischer Peso"),
    "currency_name_brl": ("巴西雷亚尔", "巴西雷亞爾", None, "巴西雷亞爾", "Brazilian Real", "ブラジルレアル", "Real brasileño", "Brasilianischer Real"),
    "currency_name_sek": ("瑞典克朗", "瑞典克朗", None, "瑞典克朗", "Swedish Krona", "スウェーデンクローナ", "Corona sueca", "Schwedische Krone"),

    # ==================== 14 预设分类展示名 ====================
    "cat_canteen": ("食堂正餐", "飯堂正餐", None, "餐廳正餐", "Dining", "食事", "Comida", "Essen"),
    "cat_takeout": ("外卖聚餐", "外賣聚餐", None, "外送聚餐", "Delivery", "外食・デリバリー", "Domicilio", "Lieferessen"),
    "cat_drinks_snacks": ("奶茶零食", "飲品零食", None, "飲料零食", "Drinks & Snacks", "カフェ・間食", "Bebidas y snacks", "Snacks & Drinks"),
    "cat_study": ("学习资料", "學習資料", None, "學習資料", "Study", "学習・書籍", "Estudios", "Studium"),
    "cat_daily": ("日用百货", "日用百貨", None, "日用百貨", "Daily Goods", "日用品", "Hogar", "Alltag"),
    "cat_transport": ("交通出行", "交通出行", None, "交通出行", "Transport", "交通", "Transporte", "Mobilität"),
    "cat_entertainment": ("休闲娱乐", "休閒娛樂", None, "休閒娛樂", "Leisure", "娯楽", "Ocio", "Freizeit"),
    "cat_shopping": ("购物", "購物", None, "購物", "Shopping", "買い物", "Compras", "Shopping"),
    "cat_other_expense": ("其他支出", "其他支出", None, "其他支出", "Other", "その他支出", "Otros gastos", "Sonstiges"),
    "cat_allowance": ("生活费", "生活費", None, "生活費", "Allowance", "仕送り・生活費", "Mesada", "Unterhalt"),
    "cat_scholarship": ("奖学金", "獎學金", None, "獎學金", "Scholarship", "奨学金", "Beca", "Stipendium"),
    "cat_part_time": ("兼职收入", "兼職收入", None, "打工收入", "Part-time", "アルバイト", "Trabajo parcial", "Nebenjob"),
    "cat_red_packet": ("红包", "利是 / 紅包", None, "紅包", "Gift Money", "お祝い・贈答", "Regalo", "Geldgeschenk"),
    "cat_other_income": ("其他收入", "其他收入", None, "其他收入", "Other Income", "その他収入", "Otros ingresos", "Sonst. Einnahmen"),

    # ==================== 权限名称与说明 ====================
    "perm_camera_title": (
        "相机权限", "相機權限", None, "相機權限",
        "Camera", "カメラ権限", "Cámara", "Kamera",
    ),
    "perm_camera_short": (
        "相机", "相機", None, "相機",
        "Camera", "カメラ", "Cámara", "Kamera",
    ),
    "perm_camera_usage": (
        "直接拍摄纸质小票、餐饮单据进行 OCR 智能识别记账与分账",
        "直接拍攝紙質收據、餐飲單據進行 OCR 智能識別記賬與分賬",
        None,
        "直接拍攝紙本收據、餐飲單據進行 OCR 智慧辨識記帳與分帳",
        "Capture paper receipts for OCR expense entry and bill splitting",
        "紙レシートを撮影してOCRで自動記帳・割り勘を行います",
        "Fotografiar recibos para OCR, registro y división de gastos",
        "Belege direkt für OCR-Erfassung und Kostenteilung fotografieren",
    ),
    "perm_camera_impact": (
        "无法使用「拍小票」拍照识别，但仍可手动记账或从相册选图",
        "無法使用「拍收據」拍照識別，但仍可手動記賬或從相簿選圖",
        None,
        "無法使用「拍收據」拍照辨識，但仍可手動記帳或從相簿選圖",
        "Camera receipt scanning unavailable; manual entry and gallery upload still work",
        "カメラでのレシート撮影は利用不可（手入力・画像選択は利用可能）",
        "Sin escaneo por cámara; el registro manual y la galería siguen activos",
        "Kamera-Scan nicht verfügbar; manuelle Eingabe & Galerie funktionieren weiter",
    ),
    "perm_media_title": (
        "相册与图片权限", "相簿與圖片權限", None, "相簿與圖片權限",
        "Photos & Media", "写真・画像権限", "Fotos y multimedia", "Fotos & Medien",
    ),
    "perm_media_short": (
        "相册图片", "相簿圖片", None, "相簿圖片",
        "Photos", "写真", "Fotos", "Fotos",
    ),
    "perm_media_usage": (
        "选取手机相册中的外卖、超市或支付截图进行 OCR 识别与账单导入",
        "選取手機相簿中的外賣、超市或支付截圖進行 OCR 識別與賬單匯入",
        None,
        "選取手機相簿中的外送、超市或付款截圖進行 OCR 辨識與帳單匯入",
        "Pick delivery, store, or payment screenshots from your gallery for OCR",
        "アルバムから注文・支払いスクショを選んでOCR解析します",
        "Elegir capturas de pedidos o pagos de tu galería para OCR",
        "Screenshots aus der Galerie für OCR und Import auswählen",
    ),
    "perm_media_impact": (
        "部分机型读取相册截图或导入账单图片可能受限",
        "部分機型讀取相簿截圖或匯入賬單圖片可能受限",
        None,
        "部分機型讀取相簿截圖或匯入帳單圖片可能受限",
        "Reading screenshots from gallery may be restricted on some devices",
        "一部端末で画像読み込みやインポートが制限される場合があります",
        "La lectura de capturas de galería puede quedar limitada",
        "Der Zugriff auf Galerie-Screenshots kann eingeschränkt sein",
    ),
    "perm_storage_title": (
        "存储与相册权限", "儲存與相簿權限", None, "儲存與相簿權限",
        "Storage & Photos", "ストレージ・写真", "Almacenamiento", "Speicher & Fotos",
    ),
    "perm_storage_short": (
        "相册存储", "相簿儲存", None, "相簿儲存",
        "Storage", "ストレージ", "Almacenamiento", "Speicher",
    ),
    "perm_storage_usage": (
        "读取相册截图与本地导出的账单文件进行识别导入",
        "讀取相簿截圖與本機匯出的賬單檔案進行識別匯入",
        None,
        "讀取相簿截圖與本機匯出的帳單檔案進行辨識匯入",
        "Read gallery screenshots and local exported bill files",
        "スクショや端末内の明細ファイルを読み込みます",
        "Leer capturas y archivos de extractos locales",
        "Galerie-Screenshots und lokale Abrechnungsdateien lesen",
    ),
    "perm_storage_impact": (
        "读取本地相册截图或导入账单文件可能出现异常",
        "讀取本機相簿截圖或匯入賬單檔案可能出現異常",
        None,
        "讀取本機相簿截圖或匯入帳單檔案可能出現異常",
        "Reading local screenshots or bill files may fail",
        "端末ファイルや画像の読み込みに失敗する場合があります",
        "Puede fallar la lectura de archivos o capturas locales",
        "Lokale Dateien oder Screenshots können evtl. nicht gelesen werden",
    ),
    "perm_notif_title": (
        "通知提醒权限", "通知提醒權限", None, "通知提醒權限",
        "Notifications", "通知権限", "Notificaciones", "Benachrichtigungen",
    ),
    "perm_notif_short": (
        "消息通知", "訊息通知", None, "訊息通知",
        "Notifications", "通知", "Notificaciones", "Mitteilungen",
    ),
    "perm_notif_usage": (
        "当本月消费接近或超出自设预算时及时发送预警提醒",
        "當本月消費接近或超出自設預算時及時發送預警提醒",
        None,
        "當本月消費接近或超出自設預算時即時發送預警提醒",
        "Send alerts when monthly spending approaches or exceeds your budget",
        "今月の支出が予算に近づいた時や超過時にアラートを通知します",
        "Avisarte cuando tus gastos se acerquen o superen tu presupuesto",
        "Warnung senden, wenn sich Ausgaben dem Monatsbudget nähern",
    ),
    "perm_notif_impact": (
        "无法接收预算预警通知，但应用内仍会正常显示超支提示",
        "無法接收預算預警通知，但應用程式內仍會正常顯示超支提示",
        None,
        "無法接收預算預警通知，但應用程式內仍會正常顯示超支提示",
        "Push alerts disabled; in-app budget warnings still appear normally",
        "プッシュ通知は届きませんが、アプリ内の予算警告は通常通り表示されます",
        "Sin alertas push; los avisos dentro de la app siguen funcionando",
        "Keine Push-Warnungen; Hinweise in der App bleiben sichtbar",
    ),

    # ==================== 协议、隐私政策与权限弹窗 ====================
    "legal_welcome_title": (
        "欢迎使用轻账校园", "歡迎使用輕賬校園", None, "歡迎使用輕帳校園",
        "Welcome to CampusLedger", "CampusLedger へようこそ", "Bienvenido a CampusLedger", "Willkommen bei CampusLedger",
    ),
    "legal_welcome_subtitle": (
        "用户协议与隐私保护声明", "用戶協議與私隱保護聲明", None, "使用者協議與隱私權保護聲明",
        "Terms of Service & Privacy Notice", "利用規約とプライバシー保護方針", "Términos de uso y privacidad", "Nutzungsbedingungen & Datenschutz",
    ),
    "legal_welcome_intro": (
        "在您进入应用前，请仔细阅读并理解以下说明。我们严格遵循合法、正当、最小必要原则保护您的账单数据与个人隐私：",
        "在您進入應用程式前，請仔細閱讀並理解以下說明。我們嚴格遵循合法、正當、最小必要原則保護您的賬單數據與個人私隱：",
        None,
        "在您進入應用程式前，請仔細閱讀並理解以下說明。我們嚴格遵循合法、正當、最小必要原則保護您的帳單資料與個人隱私：",
        "Before continuing, please review how we protect your data under strict data-minimization principles:",
        "ご利用前に以下の内容をご確認ください。最小限のデータ収集とプライバシー保護を徹底しています：",
        "Antes de continuar, revisa cómo protegemos tus datos bajo el principio de minimización:",
        "Bitte lies vor der Nutzung, wie wir deine Daten nach dem Prinzip der Datenminimierung schützen:",
    ),
    "legal_bullet_1_title": (
        "1. 仅收集必要信息", "1. 僅收集必要資訊", None, "1. 僅收集必要資訊",
        "1. Minimal Data Only", "1. 必要最小限の情報のみ収集", "1. Solo datos esenciales", "1. Nur notwendige Daten",
    ),
    "legal_bullet_1_body": (
        "仅收集实现账号登录、个人记账、宿舍分账及云同步所必需的最少信息（用户名、验证邮箱与您主动录入的账单记录），不收集通讯录、位置、设备识别码等无关信息，无任何第三方广告追踪。",
        "僅收集實現賬號登入、個人記賬、宿舍分賬及雲端同步所必需的最少資訊（用戶名、驗證電郵與您主動錄入的賬單記錄），不收集通訊錄、位置、裝置識別碼等無關資訊，無任何第三方廣告追蹤。",
        None,
        "僅收集實現帳號登入、個人記帳、宿舍分帳及雲端同步所必需的最少資訊（使用者名稱、驗證信箱與您主動輸入的帳單紀錄），不收集通訊錄、定位、裝置識別碼等無關資訊，無任何第三方廣告追蹤。",
        "We only collect data strictly needed for sign-in, expense tracking, bill splitting, and sync. No contacts, GPS location, device IDs, or third-party ad trackers.",
        "ログイン・記帳・割り勘・同期に必要な最小限の情報のみ保存します。連絡先・位置情報・広告トラッキングは一切ありません。",
        "Solo recopilamos lo imprescindible para acceso, registro, división y sincronización. Sin contactos, ubicación ni rastreadores publicitarios.",
        "Wir erheben nur Daten für Login, Buchungen, Kostenteilung und Sync. Keine Kontakte, Standortdaten oder Werbe-Tracker.",
    ),
    "legal_bullet_2_title": (
        "2. 账单隐私强脱敏", "2. 賬單私隱強脫敏", None, "2. 帳單隱私強去識別化",
        "2. Strong Bill Redaction & Local Keys", "2. 強力な個人情報マスキングとローカル鍵管理", "2. Anonimización y claves locales", "2. Starke Schwärzung & lokale Schlüssel",
    ),
    "legal_bullet_2_body": (
        "导入账单文件或使用 AI 消费顾问时，默认对姓名、手机号、银行卡号、交易单号与敏感备注进行脱敏处理且原文件即解析即销毁；您填写的 AI API Key 仅加密保存在本机，服务端零落盘、不留日志。",
        "匯入賬單檔案或使用 AI 消費顧問時，預設對姓名、手機號、銀行卡號、交易單號與敏感備註進行脫敏處理且原檔案解析完即銷毀；您填寫的 AI API Key 僅加密儲存在本機，伺服器零落盤、不留日誌。",
        None,
        "匯入帳單檔案或使用 AI 消費顧問時，預設對姓名、手機號碼、銀行卡號、交易單號與敏感備註進行去識別化處理且原檔解析完立即銷毀；您填寫的 AI API Key 僅加密儲存在本機，伺服器絕不落盤或留存日誌。",
        "Imported files are parsed and immediately deleted on the server. Names, phone numbers, card/order IDs, and sensitive notes are redacted before AI analysis; your API Key stays encrypted on-device only.",
        "明細ファイルは解析後に即時破棄され、氏名・電話番号・注文番号はAI送信前に自動マスクされます。APIキーは端末内にのみ暗号化保存されます。",
        "Los archivos importados se eliminan tras procesarse; nombres, teléfonos y códigos se ocultan antes del análisis con IA. Tu API Key permanece cifrada solo en tu dispositivo.",
        "Importierte Dateien werden nach der Auswertung sofort gelöscht; Namen, Telefon- und Bestellnummern werden vor der KI-Analyse geschwärzt. Dein API-Key bleibt verschlüsselt auf dem Gerät.",
    ),
    "legal_bullet_3_title": (
        "3. 系统权限申请说明", "3. 系統權限申請說明", None, "3. 系統權限申請說明",
        "3. System Permissions", "3. システム権限について", "3. Permisos del sistema", "3. Systemberechtigungen",
    ),
    "legal_bullet_3_body_fmt": (
        "同意协议后，应用将按安卓规范向您申请：%1$s。您可自主选择拒绝，拒绝后仅影响对应功能，不影响手动记账与账单查看，也可随时在「设置」中重新管理。",
        "同意協議後，應用程式將按 Android 規範向您申請：%1$s。您可自主選擇拒絕，拒絕後僅影響對應功能，不影響手動記賬與賬單查看，亦可隨時在「設定」中重新管理。",
        None,
        "同意協議後，應用程式將依 Android 規範向您申請：%1$s。您可自主選擇拒絕，拒絕後僅影響對應功能，不影響手動記帳與帳單查看，亦可隨時在「設定」中重新管理。",
        "After agreeing, the app may request: %1$s. Declining only affects those specific features and never blocks manual tracking; manage permissions anytime in Settings.",
        "同意後、次の権限をリクエストする場合があります：%1$s。拒否しても手入力や閲覧は継続でき、設定画面からいつでも変更可能です。",
        "Al aceptar, la app puede solicitar: %1$s. Rechazarlos solo limita esas funciones y puedes gestionarlos en Ajustes en cualquier momento.",
        "Nach Zustimmung fragt die App ggf. an: %1$s. Ablehnen schränkt nur diese Funktionen ein und lässt sich jederzeit in den Einstellungen ändern.",
    ),
    "legal_read_user_agreement": (
        "阅读《用户服务协议》", "閱讀《用戶服務協議》", None, "閱讀《使用者服務協議》",
        "Read Terms of Service", "利用規約を読む", "Leer Términos de uso", "Nutzungsbedingungen lesen",
    ),
    "legal_read_privacy_policy": (
        "阅读《隐私保护政策》", "閱讀《私隱保護政策》", None, "閱讀《隱私權保護政策》",
        "Read Privacy Policy", "プライバシーポリシーを読む", "Leer Política de privacidad", "Datenschutz lesen",
    ),
    "legal_agree_continue": (
        "同意并继续", "同意並繼續", None, "同意並繼續",
        "Agree & Continue", "同意して続行", "Aceptar y continuar", "Zustimmen & weiter",
    ),
    "legal_decline": (
        "暂不同意", "暫不同意", None, "暫不同意",
        "Decline", "同意しない", "Rechazar", "Ablehnen",
    ),
    "legal_decline_title": (
        "需要您的同意才能继续", "需要您的同意才能繼續", None, "需要您的同意才能繼續",
        "Consent Required", "同意が必要です", "Se requiere consentimiento", "Zustimmung erforderlich",
    ),
    "legal_decline_body": (
        "很遗憾，若您不同意《用户服务协议》与《隐私保护政策》，我们将无法为您提供记账、分账及同步服务。您可以重新查看条款，或选择退出应用。",
        "很遺憾，若您不同意《用戶服務協議》與《私隱保護政策》，我們將無法為您提供記賬、分賬及同步服務。您可以重新查看條款，或選擇退出應用程式。",
        None,
        "很遺憾，若您不同意《使用者服務協議》與《隱私權保護政策》，我們將無法為您提供記帳、分帳及同步服務。您可以重新查看條款，或選擇退出應用程式。",
        "Without accepting the Terms of Service and Privacy Policy, we cannot provide ledger, splitting, or sync services. You may review the terms again or exit the app.",
        "利用規約とプライバシーポリシーに同意いただけない場合、本アプリをご利用になれません。内容を再確認するか、アプリを終了できます。",
        "Sin aceptar los Términos y la Política de privacidad no podemos ofrecer el servicio. Puedes revisarlos de nuevo o salir de la app.",
        "Ohne Zustimmung zu den Bedingungen und dem Datenschutz kann die App nicht genutzt werden. Du kannst sie erneut prüfen oder die App beenden.",
    ),
    "legal_review_again": (
        "重新查看", "重新查看", None, "重新查看",
        "Review Again", "もう一度確認", "Revisar de nuevo", "Erneut prüfen",
    ),
    "legal_exit_app": (
        "退出应用", "退出應用", None, "退出應用",
        "Exit App", "アプリを終了", "Salir de la app", "App beenden",
    ),
    "legal_sheet_title": (
        "协议与隐私说明", "協議與私隱說明", None, "協議與隱私權說明",
        "Terms & Privacy", "規約とプライバシー", "Términos y privacidad", "Bedingungen & Datenschutz",
    ),
    "legal_tab_user_agreement": (
        "用户服务协议", "用戶服務協議", None, "使用者服務協議",
        "Terms of Service", "利用規約", "Términos de uso", "Nutzungsbedingungen",
    ),
    "legal_tab_privacy_policy": (
        "隐私保护政策", "私隱保護政策", None, "隱私權保護政策",
        "Privacy Policy", "プライバシー", "Privacidad", "Datenschutz",
    ),
    # 完整用户服务协议 4 节
    "legal_ua_s1_title": (
        "一、服务内容与适用范围", "一、服務內容與適用範圍", None, "一、服務內容與適用範圍",
        "1. Scope of Service", "1. サービス内容と適用範囲", "1. Alcance del servicio", "1. Leistungsumfang",
    ),
    "legal_ua_s1_body": (
        "「轻账校园」面向高校学生及日常个人用户提供记账管理、多货币消费洞察、宿舍 AA 分账、小票/外卖截图 OCR 识别、账单文件导入及可选 AI 消费复盘服务。您点击同意并开始使用本应用，即视为已阅读并同意遵守本协议。",
        "「輕賬校園」面向高校學生及日常個人用戶提供記賬管理、多貨幣消費洞察、宿舍 AA 分賬、收據/外賣截圖 OCR 識別、賬單檔案匯入及可選 AI 消費覆盤服務。您點擊同意並開始使用本應用程式，即視為已閱讀並同意遵守本協議。",
        None,
        "「輕帳校園」面向大專院校學生及日常個人使用者提供記帳管理、多幣別消費洞察、宿舍 AA 分帳、收據/外送截圖 OCR 辨識、帳單檔案匯入及可選 AI 消費復盤服務。您點擊同意並開始使用本應用程式，即視為已閱讀並同意遵守本協議。",
        "CampusLedger provides personal expense tracking, multi-currency spending insights, group bill splitting, receipt/order OCR, bill file import, and optional AI spending reviews. By agreeing and using the app, you agree to these Terms.",
        "CampusLedgerは、個人家計簿・多通貨分析・割り勘・レシートOCR・明細インポート・任意のAI支出レビューを提供します。同意して利用を開始することで本規約に同意したものとみなされます。",
        "CampusLedger ofrece registro de gastos, análisis multimoneda, división de cuentas, OCR de recibos, importación de extractos y revisión opcional con IA. Al continuar aceptas estos Términos.",
        "CampusLedger bietet Ausgabenverwaltung, Mehrwährungs-Analysen, Kostenteilung, Beleg-OCR, Dateiimport und optionale KI-Auswertungen. Mit deiner Zustimmung akzeptierst du diese Bedingungen.",
    ),
    "legal_ua_s2_title": (
        "二、账号安全与数据归属", "二、賬號安全與數據歸屬", None, "二、帳號安全與資料歸屬",
        "2. Account Security & Ownership", "2. アカウント管理とデータ帰属", "2. Seguridad de la cuenta y propiedad", "2. Kontosicherheit & Eigentum",
    ),
    "legal_ua_s2_body": (
        "您注册并使用的账号及其名下录入的个人账单、预算与分账记录归您本人所有。请妥善保管您的账号密码与自配的第三方 AI API Key，不要将账号凭证泄露给他人。您可随时在应用内新增、修改、删除记录、注销账号或退出登录。",
        "您註冊並使用的賬號及其名下錄入的個人賬單、預算與分賬記錄歸您本人所有。請妥善保管您的賬號密碼與自配的第三方 AI API Key，切勿將賬號憑證洩露予他人。您可隨時在應用程式內新增、修改、刪除記錄、註銷賬號或登出。",
        None,
        "您註冊並使用的帳號及其名下輸入的個人帳單、預算與分帳紀錄均歸您本人所有。請妥善保管您的帳號密碼與自訂的第三方 AI API Key，切勿外洩給他人。您可隨時在應用程式內新增、修改、刪除紀錄、註銷帳號或登出。",
        "All bills, budgets, and split records created under your account belong to you. Keep your password and custom third-party AI API Keys secure. You may edit, delete records, delete your account, or sign out at any time.",
        "アカウントに登録された明細・予算・割り勘データはすべてご本人に帰属します。パスワードやAPIキーは厳重に管理してください。データの編集・削除やアカウント削除はいつでも行えます。",
        "Todos tus registros, presupuestos y cuentas divididas te pertenecen. Protege tu contraseña y tus claves API de terceros. Puedes editar, borrar datos, eliminar tu cuenta o cerrar sesión en cualquier momento.",
        "Alle Buchungen, Budgets und Teilungen gehören dir. Bewahre Passwort und eigene KI-API-Keys sicher auf. Du kannst Einträge oder dein Konto jederzeit bearbeiten, löschen oder dich abmelden.",
    ),
    "legal_ua_s3_title": (
        "三、AI 顾问与第三方接口说明", "三、AI 顧問與第三方介面說明", None, "三、AI 顧問與第三方介面說明",
        "3. AI Advisor & Third-Party APIs", "3. AIアドバイザーと外部API", "3. Asesor IA y APIs de terceros", "3. KI-Berater & Drittanbieter-APIs",
    ),
    "legal_ua_s3_body": (
        "AI 消费顾问采用「用户自配模型接口（BYOK）」模式，您可自由选择兼容 OpenAI 接口规范的模型服务商或仅使用内置离线规则简报。AI 生成的消费建议仅供参考，不构成任何金融、投资或法律意见。",
        "AI 消費顧問採用「用戶自配模型介面（BYOK）」模式，您可自由選擇兼容 OpenAI 介面規範的模型服務商或僅使用內置離線規則簡報。AI 生成的消費建議僅供參考，不構成任何金融、投資或法律意見。",
        None,
        "AI 消費顧問採用「使用者自備模型介面（BYOK）」模式，您可自由選擇相容 OpenAI 介面規範的模型服務商或僅使用內建離線規則簡報。AI 生成的消費建議僅供參考，不構成任何金融、投資或法律意見。",
        "The AI Advisor uses a Bring-Your-Own-Key (BYOK) model supporting OpenAI-compatible providers, plus an offline rule-based report option. AI insights are informational only and do not constitute financial, investment, or legal advice.",
        "AIアドバイザーはBYOK（自身のAPIキー利用）方式を採用しており、OpenAI互換APIまたはオフライン自動レポートを選択できます。AIの助言は参考情報であり、金融・投資・法的助言ではありません。",
        "El Asesor IA funciona con tu propia clave (BYOK) para proveedores compatibles con OpenAI o mediante resumen sin conexión. Las sugerencias son solo orientativas y no constituyen asesoramiento financiero ni legal.",
        "Der KI-Berater nutzt das BYOK-Prinzip (eigener API-Key) für OpenAI-kompatible Anbieter oder einen Offline-Regelbericht. KI-Hinweise dienen nur zur Orientierung und stellen keine Finanz- oder Rechtsberatung dar.",
    ),
    "legal_ua_s4_title": (
        "四、合法合规使用规范", "四、合法合規使用規範", None, "四、合法合規使用規範",
        "4. Acceptable Use", "4. 適切な利用について", "4. Uso aceptable", "4. Zulässige Nutzung",
    ),
    "legal_ua_s4_body": (
        "请确保您上传的账单截图、导入文件与备注内容合法合规，不包含侵犯他人隐私或违反法律法规的信息。因网络波动、第三方模型服务商限流或不可抗力导致的临时服务中断，我们将尽快协助恢复。",
        "請確保您上載的賬單截圖、匯入檔案與備註內容合法合規，不包含侵犯他人私隱或違反法律法規的資訊。因網絡波動、第三方模型服務商限流或不可抗力導致的臨時服務中斷，我們將盡快協助恢復。",
        None,
        "請確保您上傳的帳單截圖、匯入檔案與備註內容合法合規，不包含侵害他人隱私或違反法律法規的資訊。因網路波動、第三方模型服務商限流或不可抗力導致的暫時服務中斷，我們將盡快協助恢復。",
        "Ensure uploaded receipts, imported files, and notes comply with applicable laws and respect others' privacy. Temporary outages caused by network issues, third-party API limits, or force majeure will be addressed promptly.",
        "アップロードする画像・ファイル・メモは法令および他者のプライバシーを侵害しない内容としてください。通信障害や外部API制限による一時的な中断は速やかに復旧対応します。",
        "Asegúrate de que tus archivos, capturas y notas cumplan la ley y respeten la privacidad ajena. Las interrupciones temporales por red o límites de terceros se atenderán lo antes posible.",
        "Bitte stelle sicher, dass hochgeladene Belege, Dateien und Notizen geltendes Recht und die Privatsphäre Dritter wahren. Vorübergehende Störungen durch Netz oder Drittanbieter werden schnellstmöglich behoben.",
    ),
    # 完整隐私保护政策 4 节
    "legal_pp_s1_title": (
        "一、我们仅收集实现功能所需的最少信息", "一、我們僅收集實現功能所需的最少資訊", None, "一、我們僅收集實現功能所需的最少資訊",
        "1. Data Minimization", "1. 最小限のデータ収集", "1. Minimización de datos", "1. Datenminimierung",
    ),
    "legal_pp_s1_body": (
        "我们严格恪守「最小必要」原则：仅收集账号登录所需的用户名、验证邮箱与加密摘要密码，以及您主动录入或导入的记账/分账明细。我们不收集通讯录、精准定位、通话记录、短信、设备 IMEI/MAC 等无关个人信息，也不接入任何第三方广告或营销追踪 SDK。",
        "我們嚴格恪守「最小必要」原則：僅收集賬號登入所需的用戶名、驗證電郵與加密摘要密碼，以及您主動錄入或匯入的記賬/分賬明細。我們不收集通訊錄、精準定位、通話記錄、短訊、裝置 IMEI/MAC 等無關個人資訊，亦不接入任何第三方廣告或營銷追蹤 SDK。",
        None,
        "我們嚴格恪守「最小必要」原則：僅收集帳號登入所需的使用者名稱、驗證電子郵件與加密雜湊密碼，以及您主動輸入或匯入的記帳/分帳明細。我們不收集通訊錄、精準定位、通話紀錄、簡訊、裝置 IMEI/MAC 等無關個資，亦不接入任何第三方廣告或行銷追蹤 SDK。",
        "We strictly collect only what is needed: username, verified email, salted password hash, and ledger/split records you enter or import. We never collect contacts, GPS location, call logs, SMS, device IMEI/MAC, or include ad/tracking SDKs.",
        "ログイン用のユーザー名・認証メール・ハッシュ化パスワードと、ご自身が登録した家計・割り勘データのみを保存します。連絡先・位置情報・通話履歴・広告SDKは一切含みません。",
        "Solo recopilamos nombre de usuario, correo verificado, contraseña cifrada y los movimientos que registres o importes. Nunca recopilamos contactos, GPS, llamadas, SMS ni SDKs publicitarios.",
        "Wir speichern nur Benutzername, verifizierte E-Mail, gehashtes Passwort sowie deine Buchungs- und Teilungsdaten. Keine Kontakte, Standortdaten, Anruflisten oder Werbe-SDKs.",
    ),
    "legal_pp_s2_title": (
        "二、账单隐私脱敏与密钥安全", "二、賬單私隱脫敏與密鑰安全", None, "二、帳單隱私去識別化與金鑰安全",
        "2. Redaction & Key Security", "2. 個人情報マスクとキー保護", "2. Anonimización y seguridad de claves", "2. Schwärzung & Schlüsselsicherheit",
    ),
    "legal_pp_s2_body": (
        "1）导入账单文件（最大 50MB）及发起 AI 消费分析时，服务端流式解析并在完成后立即物理销毁原文件；默认开启强隐私脱敏机制，自动隐藏或替换其中的真实姓名、手机号、银行卡号、交易流水号及敏感备注。\n"
        "2）应用内提供「金额隐私遮挡」开关，开启后首页与账单列表金额显示为遮罩符，方便公共场合防窥查看。\n"
        "3）您填写的第三方 AI API Key 仅通过 Android Jetpack EncryptedSharedPreferences 加密存储于本机，仅在发起分析时按需透传，服务端绝不落盘、绝不记录日志。",
        "1）匯入賬單檔案（最大 50MB）及發起 AI 消費分析時，伺服器串流解析並在完成後立即物理銷毀原檔案；預設開啟強私隱脫敏機制，自動隱藏或替換其中的真實姓名、手機號、銀行卡號、交易流水號及敏感備註。\n"
        "2）應用程式內提供「金額私隱遮擋」開關，開啟後首頁與賬單列表金額顯示為遮罩符，方便公共場合防窺查看。\n"
        "3）您填寫的第三方 AI API Key 僅透過 Android Jetpack EncryptedSharedPreferences 加密儲存在本機，僅於發起分析時按需透傳，伺服器絕不落盤、絕不記錄日誌。",
        None,
        "1）匯入帳單檔案（最大 50MB）及發起 AI 消費分析時，伺服器串流解析並在完成後立即實體銷毀原檔；預設開啟強隱私去識別化機制，自動隱藏或替換其中的真實姓名、手機號碼、銀行卡號、交易流水號及敏感備註。\n"
        "2）應用程式內提供「金額隱私遮蔽」開關，開啟後首頁與帳單列表金額顯示為遮蔽符號，方便公共場合防窺查看。\n"
        "3）您填寫的第三方 AI API Key 僅透過 Android Jetpack EncryptedSharedPreferences 加密儲存在本機，僅在發起分析時按需透傳，伺服器絕不寫入磁碟或留存日誌。",
        "1) Uploaded bill files (up to 50 MB) are streamed and immediately deleted after parsing; names, phones, card/order IDs, and sensitive notes are redacted before AI analysis.\n"
        "2) Amount Privacy Mask hides displayed figures across dashboards and lists in public spaces.\n"
        "3) Your AI API Keys are encrypted on-device with Android EncryptedSharedPreferences and never stored or logged on our server.",
        "1）明細ファイル（最大50MB）は解析後にサーバーから即時削除され、氏名・電話番号・注文番号はAI送信前に自動マスクされます。\n"
        "2）金額プライバシーマスク機能により、外出先でも画面の金額を隠せます。\n"
        "3）AI APIキーは端末内のEncryptedSharedPreferencesで暗号化保存され、サーバーには一切保存・記録されません。",
        "1) Los archivos subidos (hasta 50 MB) se procesan en flujo y se eliminan al instante; nombres, teléfonos y códigos se ocultan antes de enviar a la IA.\n"
        "2) El modo privacidad oculta los importes en pantalla en lugares públicos.\n"
        "3) Tus API Keys se cifran localmente con EncryptedSharedPreferences y nunca se guardan ni registran en el servidor.",
        "1) Hochgeladene Dateien (bis 50 MB) werden gestreamt und direkt nach dem Parsen gelöscht; Namen, Nummern und sensible Notizen werden vor der KI-Analyse geschwärzt.\n"
        "2) Die Betragsmaskierung verbirgt Zahlen in der Öffentlichkeit.\n"
        "3) Deine KI-API-Keys bleiben verschlüsselt auf dem Gerät (EncryptedSharedPreferences) und werden serverseitig nie gespeichert oder protokolliert.",
    ),
    "legal_pp_s3_title": (
        "三、安卓系统权限使用清单", "三、Android 系統權限使用清單", None, "三、Android 系統權限使用清單",
        "3. Android Permission Usage", "3. Android権限の利用目的", "3. Uso de permisos de Android", "3. Verwendung von Android-Rechten",
    ),
    "legal_pp_s3_body": (
        "• 相机权限（CAMERA）：仅在您主动点击「拍小票」进行 OCR 识别时调用，不会后台静默拍照。\n"
        "• 相册与图片权限（READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE）：仅在您主动选取截图及导入账单文件时读取所选内容。\n"
        "• 通知权限（POST_NOTIFICATIONS，Android 13+）：仅用于预算预警和您开启的每日记账提醒。\n"
        "• 网络权限（INTERNET）：用于账单云端同步、多人分账与 OCR/AI 接口请求。\n"
        "以上运行时权限均需经您明确同意，拒绝后不会强制退出应用，仅影响对应单项功能。",
        "• 相機權限（CAMERA）：僅在您主動點擊「拍收據」進行 OCR 識別時調用，不會在後台靜默拍照。\n"
        "• 相簿與圖片權限（READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE）：僅在您主動選取截圖及匯入賬單檔案時讀取所選內容。\n"
        "• 通知權限（POST_NOTIFICATIONS，Android 13+）：僅用於預算預警及您開啟的每日記賬提醒。\n"
        "• 網絡權限（INTERNET）：用於賬單雲端同步、多人分賬與 OCR/AI 介面請求。\n"
        "以上執行期權限均須經您明確同意，拒絕後不會強制退出應用，僅影響對應單項功能。",
        None,
        "• 相機權限（CAMERA）：僅在您主動點擊「拍收據」進行 OCR 辨識時呼叫，不會在背景靜默拍照。\n"
        "• 相簿與圖片權限（READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE）：僅在您主動選取截圖及匯入帳單檔案時讀取所選內容。\n"
        "• 通知權限（POST_NOTIFICATIONS，Android 13+）：僅用於預算預警及您開啟的每日記帳提醒。\n"
        "• 網路權限（INTERNET）：用於帳單雲端同步、多人分帳與 OCR/AI 介面請求。\n"
        "以上執行期權限均須經您明確同意，拒絕後不會強制退出應用，僅影響對應單項功能。",
        "• Camera (CAMERA): Used only when you scan a receipt for OCR.\n"
        "• Photos/Storage (READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE): Used only when picking screenshots or bill files.\n"
        "• Notifications (POST_NOTIFICATIONS, Android 13+): Used only for budget alerts and daily reminders you enable.\n"
        "• Internet (INTERNET): Used for cloud sync, group splits, and OCR/AI requests.\n"
        "All runtime permissions are optional; denying one only limits that feature.",
        "・カメラ（CAMERA）：レシート撮影OCR操作時のみ使用します。\n"
        "・写真／ストレージ：画像や明細ファイルの選択時のみ読み込みます。\n"
        "・通知（Android 13+）：予算アラートと有効化した毎日のリマインダーのみに使用します。\n"
        "・ネットワーク：クラウド同期・割り勘・OCR/AI通信に使用します。\n"
        "権限を拒否してもアプリは終了せず、該当機能のみ制限されます。",
        "• Cámara (CAMERA): Solo al escanear recibos con OCR.\n"
        "• Fotos/Almacenamiento: Solo al elegir capturas o archivos de extractos.\n"
        "• Notificaciones (Android 13+): Solo para alertas de presupuesto y recordatorios diarios.\n"
        "• Internet: Para sincronización, división de gastos y peticiones OCR/IA.\n"
        "Todos los permisos son opcionales y nunca bloquean el acceso general.",
        "• Kamera (CAMERA): Nur beim aktiven Beleg-Scan für OCR.\n"
        "• Fotos/Speicher: Nur beim Auswählen von Screenshots oder Abrechnungen.\n"
        "• Benachrichtigungen (Android 13+): Nur für Budgetwarnungen und aktivierte Erinnerungen.\n"
        "• Internet: Für Cloud-Sync, Kostenteilung und OCR/KI-Anfragen.\n"
        "Alle Berechtigungen sind optional und schränken bei Ablehnung nur die jeweilige Funktion ein.",
    ),
    "legal_pp_s4_title": (
        "四、您的隐私控制权", "四、您的私隱控制權", None, "四、您的隱私控制權",
        "4. Your Privacy Controls", "4. プライバシー管理機能", "4. Tu control de privacidad", "4. Deine Datenschutzkontrolle",
    ),
    "legal_pp_s4_body": (
        "您可以随时在「设置」中清理本机 OCR 临时图片缓存、开启/关闭发送前隐私脱敏与金额隐私遮挡、清除模拟数据、管理或撤回系统权限，或永久注销账号。如有疑问，欢迎通过开源仓库渠道反馈。",
        "您可以隨時在「設定」中清理本機 OCR 暫存圖片快取、開啟/關閉發送前私隱脫敏與金額私隱遮擋、清除模擬數據、管理或撤回系統權限，或永久註銷賬號。如有疑問，歡迎透過開源倉庫渠道反饋。",
        None,
        "您可以隨時在「設定」中清理本機 OCR 暫存圖片快取、開啟/關閉傳送前隱私去識別化與金額隱私遮蔽、清除模擬資料、管理或撤回系統權限，或永久註銷帳號。如有疑問，歡迎透過開源倉庫回饋。",
        "In Settings you can clear local OCR image cache, toggle redaction and amount masking, remove demo data, manage permissions, or permanently delete your account. Questions are welcome via our GitHub repository.",
        "設定画面からいつでもOCRキャッシュ削除、マスキング設定、デモデータ消去、権限変更、アカウント完全削除を行えます。ご不明点はGitHubリポジトリまでご連絡ください。",
        "Desde Ajustes puedes limpiar la caché OCR, activar o desactivar el enmascaramiento, borrar datos de prueba, gestionar permisos o eliminar tu cuenta permanentemente.",
        "In den Einstellungen kannst du jederzeit den OCR-Cache leeren, Schwärzung/Maskierung steuern, Demodaten entfernen, Rechte verwalten oder dein Konto dauerhaft löschen.",
    ),
    "perm_denied_title": (
        "部分权限已被拒绝", "部分權限已被拒絕", None, "部分權限已被拒絕",
        "Some Permissions Denied", "一部の権限が拒否されました", "Permisos denegados", "Berechtigungen abgelehnt",
    ),
    "perm_denied_subtitle": (
        "该权限拒绝可能导致部分功能异常", "拒絕該權限可能導致部分功能異常", None, "拒絕該權限可能導致部分功能異常",
        "Some features may not work properly", "一部機能が利用できない場合があります", "Algunas funciones pueden quedar limitadas", "Einige Funktionen sind eingeschränkt",
    ),
    "perm_denied_body_fmt": (
        "您拒绝了「%1$s」权限。以下功能可能因此无法正常使用，您可随时在「设置 → 一键获取权限」中重新开启：",
        "您拒絕了「%1$s」權限。以下功能可能因此無法正常使用，您可隨時在「設定 → 一鍵獲取權限」中重新開啟：",
        None,
        "您拒絕了「%1$s」權限。以下功能可能因此無法正常使用，您可隨時在「設定 → 一鍵取得權限」中重新開啟：",
        "You declined %1$s. The features below may be affected; you can re-enable them anytime in Settings:",
        "「%1$s」が拒否されました。以下の機能が制限されますが、設定画面からいつでも有効化できます：",
        "Rechazaste %1$s. Estas funciones pueden verse afectadas; puedes activarlas en Ajustes:",
        "Du hast %1$s abgelehnt. Folgende Funktionen sind betroffen und lassen sich in den Einstellungen aktivieren:",
    ),
    "perm_permanently_denied_hint": (
        "系统已限制重复弹窗，请前往系统「应用权限」页面手动允许，返回应用后将自动生效。",
        "系統已限制重複彈窗，請前往系統「應用權限」頁面手動允許，返回應用程式後將自動生效。",
        None,
        "系統已限制重複彈窗，請前往系統「應用程式權限」頁面手動允許，返回後將自動生效。",
        "Android has disabled further prompts. Enable permissions manually in System Settings and return to the app.",
        "システムの制限により再表示できません。端末の「アプリ権限」から手動で許可してください。",
        "El sistema bloqueó nuevos avisos. Activa los permisos manualmente en los ajustes del sistema.",
        "System-Abfragen wurden deaktiviert. Bitte erteile die Rechte manuell in den Systemeinstellungen.",
    ),
    "perm_open_system_settings": (
        "前往系统设置开启", "前往系統設定開啟", None, "前往系統設定開啟",
        "Open System Settings", "システム設定を開く", "Abrir ajustes del sistema", "Systemeinstellungen öffnen",
    ),
    "perm_retry_request": (
        "重新授权", "重新授權", None, "重新授權",
        "Grant Again", "再リクエスト", "Volver a pedir", "Erneut anfragen",
    ),
    "perm_use_anyway": (
        "先去使用", "先去使用", None, "先去使用",
        "Continue Anyway", "このまま使う", "Usar igualmente", "Trotzdem weiter",
    ),
    "perm_sheet_title": (
        "应用权限管理", "應用權限管理", None, "應用程式權限管理",
        "App Permissions", "アプリの権限", "Permisos de la app", "App-Berechtigungen",
    ),
    "perm_all_ready_banner": (
        "所有运行所需权限均已授权，拍照 OCR、相册选图与预算提醒均可正常使用。",
        "所有運行所需權限均已授權，拍照 OCR、相簿選圖與預算提醒均可正常使用。",
        None,
        "所有執行所需權限均已授權，拍照 OCR、相簿選圖與預算提醒均可正常使用。",
        "All required permissions are enabled for receipt OCR, gallery import, and budget alerts.",
        "すべての権限が許可済みです。レシートOCR・画像選択・予算通知をそのまま利用できます。",
        "Todos los permisos están activos para OCR, galería y alertas de presupuesto.",
        "Alle erforderlichen Berechtigungen für OCR, Galerie und Budgetwarnungen sind aktiv.",
    ),
    "perm_missing_banner_fmt": (
        "还有 %1$d 项权限未开启，拒绝权限可能导致对应功能异常。",
        "還有 %1$d 項權限未開啟，拒絕權限可能導致對應功能異常。",
        None,
        "還有 %1$d 項權限未開啟，拒絕權限可能導致對應功能異常。",
        "%1$d permission(s) are still off; related features may be limited.",
        "未許可の権限が %1$d 件あります。一部機能が制限される場合があります。",
        "Faltan %1$d permiso(s) por activar; algunas funciones pueden limitarse.",
        "Noch %1$d Berechtigung(en) aus; zugehörige Funktionen sind eingeschränkt.",
    ),
    "perm_grant_missing": (
        "一键获取未开启权限", "一鍵獲取未開啟權限", None, "一鍵取得未開啟權限",
        "Grant Missing Permissions", "未許可の権限をまとめて許可", "Conceder permisos faltantes", "Fehlende Rechte anfragen",
    ),
    "perm_try_in_app": (
        "再次尝试应用内授权", "再次嘗試應用內授權", None, "再次嘗試應用內授權",
        "Try In-App Prompt Again", "アプリ内で再試行", "Reintentar en la app", "In-App erneut versuchen",
    ),
    "perm_open_system_short": (
        "前往系统权限设置", "前往系統權限設定", None, "前往系統權限設定",
        "System Permission Settings", "端末の権限設定へ", "Ajustes de permisos", "Systemrechte öffnen",
    ),

    # ==================== 认证与人机验证 ====================
    "auth_tab_login": ("登录", "登入", None, "登入", "Sign In", "ログイン", "Iniciar sesión", "Anmelden"),
    "auth_tab_register": ("注册", "註冊", None, "註冊", "Sign Up", "新規登録", "Registrarse", "Registrieren"),
    "auth_tab_reset": ("找回密码", "找回密碼", None, "重設密碼", "Reset", "再設定", "Recuperar", "Zurücksetzen"),
    "auth_username_label": ("用户名", "用戶名", None, "使用者名稱", "Username", "ユーザー名", "Usuario", "Benutzername"),
    "auth_username_hint": ("输入用户名", "輸入用戶名", None, "輸入使用者名稱", "Enter username", "ユーザー名を入力", "Ingresa tu usuario", "Benutzername eingeben"),
    "auth_password_label": ("密码", "密碼", None, "密碼", "Password", "パスワード", "Contraseña", "Passwort"),
    "auth_password_hint": ("至少 6 位密码", "至少 6 位密碼", None, "至少 6 位密碼", "At least 6 characters", "6文字以上のパスワード", "Mínimo 6 caracteres", "Mindestens 6 Zeichen"),
    "auth_new_password_label": ("新密码", "新密碼", None, "新密碼", "New Password", "新しいパスワード", "Nueva contraseña", "Neues Passwort"),
    "auth_confirm_password_label": ("确认密码", "確認密碼", None, "確認密碼", "Confirm Password", "パスワード確認", "Confirmar contraseña", "Passwort bestätigen"),
    "auth_email_label": ("邮箱", "電郵", None, "電子郵件", "Email", "メールアドレス", "Correo electrónico", "E-Mail"),
    "auth_email_hint": ("用于接收 6 位验证码", "用於接收 6 位驗證碼", None, "用於接收 6 位驗證碼", "Enter your email address", "認証コード受信用のメール", "Tu correo electrónico", "Deine E-Mail-Adresse"),
    "auth_code_label": ("邮箱验证码", "電郵驗證碼", None, "電子郵件驗證碼", "Verification Code", "認証コード", "Código de verificación", "Bestätigungscode"),
    "auth_code_hint": ("6 位数字", "6 位數字", None, "6 位數字", "6 digits", "6桁の数字", "6 dígitos", "6 Ziffern"),
    "auth_send_code": ("发送验证码", "發送驗證碼", None, "發送驗證碼", "Send Code", "コード送信", "Enviar código", "Code senden"),
    "auth_resend_cooldown_fmt": ("%1$ds 后重发", "%1$ds 後重發", None, "%1$ds 後重發", "Resend (%1$ds)", "%1$d秒後に再送", "Reenviar (%1$ds)", "Neu (%1$ds)"),
    "auth_btn_login": ("登录", "登入", None, "登入", "Sign In", "ログイン", "Entrar", "Anmelden"),
    "auth_btn_register": ("验证并注册", "驗證並註冊", None, "驗證並註冊", "Verify & Sign Up", "認証して登録", "Verificar y registrarse", "Prüfen & registrieren"),
    "auth_btn_reset": ("重置密码", "重設密碼", None, "重設密碼", "Reset Password", "パスワード再設定", "Restablecer contraseña", "Passwort zurücksetzen"),
    "auth_forgot_password": ("忘记密码？", "忘記密碼？", None, "忘記密碼？", "Forgot password?", "パスワードを忘れた方", "¿Olvidaste tu contraseña?", "Passwort vergessen?"),
    "auth_back_to_login": ("返回登录", "返回登入", None, "返回登入", "Back to Sign In", "ログインへ戻る", "Volver al inicio", "Zurück zum Login"),
    "captcha_title": ("安全验证", "安全驗證", None, "安全驗證", "Security Check", "セキュリティ認証", "Verificación", "Sicherheitsprüfung"),
    "captcha_subtitle": (
        "检测到需进一步安全确认，请完成滑块验证",
        "檢測到需進一步安全確認，請完成滑塊驗證",
        None,
        "偵測到需進一步安全確認，請完成滑塊驗證",
        "Please complete the slider check to continue",
        "安全確認のためスライダー認証を完了してください",
        "Completa el deslizador para continuar",
        "Bitte führe die Schieberegler-Prüfung durch",
    ),
    "captcha_missing_url": (
        "服务端已开启人机验证，但尚未配置验证页地址",
        "伺服器已開啟人機驗證，但尚未配置驗證頁地址",
        None,
        "伺服器已開啟人機驗證，但尚未設定驗證頁網址",
        "Captcha is enabled on server without a verification URL",
        "サーバーの認証ページURLが未設定です",
        "Falta la URL de verificación en el servidor",
        "Captcha-URL ist auf dem Server nicht konfiguriert",
    ),
    "captcha_load_failed": (
        "安全验证页加载失败，请检查网络连接后重试",
        "安全驗證頁載入失敗，請檢查網絡連線後重試",
        None,
        "安全驗證頁載入失敗，請檢查網路連線後重試",
        "Failed to load verification page. Check your connection.",
        "認証ページの読み込みに失敗しました。通信環境をご確認ください。",
        "Error al cargar la verificación. Revisa tu conexión.",
        "Prüfseite konnte nicht geladen werden. Bitte Netz prüfen.",
    ),
    "captcha_empty_token": (
        "验证凭证为空，请重试", "驗證憑證為空，請重試", None, "驗證憑證為空，請重試",
        "Verification token is empty. Please retry.", "認証トークンが空です。再試行してください。", "Token vacío. Inténtalo de nuevo.", "Leeres Token. Bitte erneut versuchen.",
    ),
    "captcha_failed_default": (
        "安全验证未通过，请重试", "安全驗證未通過，請重試", None, "安全驗證未通過，請重試",
        "Security check failed. Please try again.", "認証に失敗しました。再試行してください。", "Verificación fallida. Reinténtalo.", "Prüfung fehlgeschlagen. Erneut versuchen.",
    ),

    # ==================== 设置页 ====================
    "settings_title": ("设置", "設定", None, "設定", "Settings", "設定", "Ajustes", "Einstellungen"),
    "settings_section_language_currency": (
        "语言与货币", "語言與貨幣", None, "語言與貨幣",
        "Language & Currency", "言語と通貨", "Idioma y moneda", "Sprache & Währung",
    ),
    "settings_row_language": (
        "界面语言", "介面語言", None, "介面語言",
        "Language", "言語", "Idioma", "Sprache",
    ),
    "settings_row_currency": (
        "默认货币", "預設貨幣", None, "預設貨幣",
        "Default Currency", "既定の通貨", "Moneda predeterminada", "Standardwährung",
    ),
    "settings_currency_footer": (
        "未单独指定币种的账单、预算与分账均沿用默认货币；手动记账时也可为单笔账单选择独立币种（不做汇率换算）。",
        "未單獨指定幣種的賬單、預算與分賬均沿用預設貨幣；手動記賬時亦可為單筆賬單選擇獨立幣種（不做匯率換算）。",
        None,
        "未單獨指定幣別的帳單、預算與分帳均沿用預設貨幣；手動記帳時也可為單筆帳單選擇獨立幣別（不做匯率換算）。",
        "Bills without a specific currency, budgets, and splits follow the default currency. You can still pick another currency per manual entry (no FX conversion).",
        "通貨未指定の明細・予算・割り勘は既定通貨で表示されます。手入力時は1件ごとに別通貨も選べます（為替換算なし）。",
        "Los gastos sin moneda propia, presupuestos y divisiones usan la moneda base. Puedes elegir otra moneda en cada gasto manual (sin conversión).",
        "Buchungen ohne eigene Währung, Budgets und Teilungen nutzen die Standardwährung. Pro manueller Buchung ist eine eigene Währung wählbar (ohne Umrechnung).",
    ),
    "settings_section_ai": ("AI 消费顾问", "AI 消費顧問", None, "AI 消費顧問", "AI Advisor", "AIアドバイザー", "Asesor IA", "KI-Berater"),
    "settings_section_budget": ("预算与记账", "預算與記賬", None, "預算與記帳", "Budget & Ledger", "予算と記帳", "Presupuesto y registro", "Budget & Buchung"),
    "settings_section_reminders": ("提醒与通知", "提醒與通知", None, "提醒與通知", "Reminders & Alerts", "リマインダーと通知", "Recordatorios y alertas", "Erinnerungen & Hinweise"),
    "settings_section_appearance": ("外观与隐私", "外觀與私隱", None, "外觀與隱私", "Appearance & Privacy", "外観とプライバシー", "Apariencia y privacidad", "Design & Datenschutz"),
    "settings_section_permissions": ("权限与合规", "權限與合規", None, "權限與合規", "Permissions & Legal", "権限と規約", "Permisos y legal", "Rechte & Rechtliches"),
    "settings_section_data": ("数据管理", "數據管理", None, "資料管理", "Data Management", "データ管理", "Gestión de datos", "Datenverwaltung"),
    "settings_section_demo": ("演示数据", "演示數據", None, "示範資料", "Demo Data", "デモデータ", "Datos de prueba", "Demodaten"),
    "settings_section_account": ("账号", "賬號", None, "帳號", "Account", "アカウント", "Cuenta", "Konto"),
    "settings_theme_mode": ("主题模式", "主題模式", None, "主題模式", "Theme", "テーマ", "Tema", "Design"),
    "settings_theme_system": ("跟随系统", "跟隨系統", None, "跟隨系統", "System", "システム", "Sistema", "System"),
    "settings_theme_light": ("浅色", "淺色", None, "淺色", "Light", "ライト", "Claro", "Hell"),
    "settings_theme_dark": ("深色", "深色", None, "深色", "Dark", "ダーク", "Oscuro", "Dunkel"),
    "settings_hide_amounts": ("金额隐私遮挡", "金額私隱遮擋", None, "金額隱私遮蔽", "Hide Amounts", "金額を隠す", "Ocultar importes", "Beträge verbergen"),
    "settings_hide_amounts_sub_fmt": (
        "开启后首页与账单金额显示为 %1$s，核对小票与编辑页除外",
        "開啟後首頁與賬單金額顯示為 %1$s，核對收據與編輯頁除外",
        None,
        "開啟後首頁與帳單金額顯示為 %1$s，核對收據與編輯頁除外",
        "Displays %1$s on dashboard and lists (editing & receipt review unaffected)",
        "ホームや一覧の金額を %1$s で隠します（編集・OCR確認画面を除く）",
        "Muestra %1$s en resumen y listas (excepto al editar o revisar recibos)",
        "Zeigt %1$s in Übersicht & Listen (außer beim Bearbeiten/OCR)",
    ),
    "settings_clear_cache": ("清理 OCR 图片缓存", "清理 OCR 圖片快取", None, "清理 OCR 圖片快取", "Clear OCR Image Cache", "OCR画像キャッシュ削除", "Limpiar caché OCR", "OCR-Cache leeren"),
    "settings_clearing_cache": ("清理中…", "清理中…", None, "清理中…", "Clearing…", "削除中…", "Limpiando…", "Wird geleert…"),
    "settings_monthly_budget": ("本月消费总预算", "本月消費總預算", None, "本月消費總預算", "Monthly Budget", "今月の総予算", "Presupuesto mensual", "Monatsbudget"),
    "settings_warning_threshold": ("预警阈值", "預警閾值", None, "預警門檻", "Alert Threshold", "警告ライン", "Umbral de aviso", "Warnschwelle"),
    "settings_ocr_mode": ("OCR 默认模式", "OCR 預設模式", None, "OCR 預設模式", "Default OCR Mode", "OCR既定モード", "Modo OCR", "OCR-Standardmodus"),
    "settings_ocr_mode_auto": ("智能自动", "智能自動", None, "智慧自動", "Auto", "自動判別", "Auto", "Auto"),
    "settings_ocr_mode_receipt": ("纸质小票", "紙質收據", None, "紙本收據", "Receipt", "紙レシート", "Recibo", "Beleg"),
    "settings_ocr_mode_takeout": ("外卖截图", "外賣截圖", None, "外送截圖", "Order Shot", "注文スクショ", "Pedido", "Liefer-Shot"),
    "settings_default_category": ("记一笔默认分类", "記一筆預設分類", None, "記一筆預設分類", "Default Category", "既定カテゴリ", "Categoría base", "Standardkategorie"),
    "settings_ask_every_time": ("每次手选", "每次手選", None, "每次手選", "Ask every time", "毎回選択", "Elegir siempre", "Jedes Mal wählen"),
    "settings_budget_notify": ("预算超支 / 预警通知", "預算超支 / 預警通知", None, "預算超支 / 預警通知", "Budget Alerts", "予算超過アラート", "Alertas de presupuesto", "Budget-Warnungen"),
    "settings_daily_reminder": ("每日记账提醒", "每日記賬提醒", None, "每日記帳提醒", "Daily Reminder", "毎日の記帳リマインダー", "Recordatorio diario", "Tägliche Erinnerung"),
    "settings_grant_all_perms": ("一键获取权限", "一鍵獲取權限", None, "一鍵取得權限", "Grant Permissions", "権限をまとめて許可", "Conceder permisos", "Rechte anfragen"),
    "settings_perm_details": ("权限详情与状态", "權限詳情與狀態", None, "權限詳情與狀態", "Permission Status", "権限の状態", "Estado de permisos", "Berechtigungsstatus"),
    "settings_legal_row": ("用户协议与隐私政策", "用戶協議與私隱政策", None, "使用者協議與隱私權政策", "Terms & Privacy Policy", "利用規約とプライバシー", "Términos y privacidad", "Bedingungen & Datenschutz"),
    "settings_export_month": ("导出本月账单 CSV", "匯出本月賬單 CSV", None, "匯出本月帳單 CSV", "Export Monthly CSV", "今月の明細をCSV出力", "Exportar CSV del mes", "Monats-CSV exportieren"),
    "settings_export_all": ("导出全部账单 CSV", "匯出全部賬單 CSV", None, "匯出全部帳單 CSV", "Export All Bills CSV", "全明細をCSV出力", "Exportar todos en CSV", "Alle als CSV exportieren"),
    "settings_recurring_row": ("周期账单与固定收支", "週期賬單與固定收支", None, "週期帳單與固定收支", "Recurring Bills", "定期収支テンプレート", "Pagos recurrentes", "Wiederkehrende Posten"),
    "settings_load_demo": ("载入模拟大学生数据", "載入模擬大學生數據", None, "載入模擬大學生資料", "Load Sample Data", "サンプルデータを読み込む", "Cargar datos de ejemplo", "Beispieldaten laden"),
    "settings_clear_demo": ("清除模拟数据", "清除模擬數據", None, "清除模擬資料", "Clear Sample Data", "サンプルデータを削除", "Borrar datos de ejemplo", "Beispieldaten löschen"),
    "settings_verify_email": ("验证邮箱", "驗證電郵", None, "驗證信箱", "Verified Email", "認証メール", "Correo verificado", "Bestätigte E-Mail"),
    "settings_version": ("版本", "版本", None, "版本", "Version", "バージョン", "Versión", "Version"),
    "settings_check_update": ("检查更新", "檢查更新", None, "檢查更新", "Check for Updates", "アップデート確認", "Buscar actualizaciones", "Nach Updates suchen"),
    "settings_checking": ("检查中…", "檢查中…", None, "檢查中…", "Checking…", "確認中…", "Buscando…", "Prüfe…"),
    "settings_repo": ("仓库地址", "倉庫地址", None, "專案倉庫", "Repository", "リポジトリ", "Repositorio", "Repository"),
    "settings_change_password": ("修改密码", "修改密碼", None, "修改密碼", "Change Password", "パスワード変更", "Cambiar contraseña", "Passwort ändern"),
    "settings_delete_account": ("注销账号", "註銷賬號", None, "註銷帳號", "Delete Account", "アカウント削除", "Eliminar cuenta", "Konto löschen"),
    "settings_logout": ("退出登录", "登出賬號", None, "登出帳號", "Sign Out", "ログアウト", "Cerrar sesión", "Abmelden"),
    "settings_ai_entry_title": ("AI 消费顾问", "AI 消費顧問", None, "AI 消費顧問", "AI Spending Advisor", "AI消費アドバイザー", "Asesor de gastos IA", "KI-Ausgabenberater"),
    "settings_ai_entry_sub": ("生成消费画像、隐患分析与省钱建议", "生成消費畫像、隱患分析與慳錢建議", None, "生成消費畫像、隱患分析與省錢建議", "Spending profile, risk alerts & saving tips", "支出傾向・リスク分析・節約アドバイスを作成", "Perfil de gasto, alertas y plan de ahorro", "Ausgabenprofil, Risiken & Spartipps"),
    "settings_privacy_desensitize": ("发送前隐私脱敏", "發送前私隱脫敏", None, "傳送前隱私去識別化", "Redact Before AI", "AI送信前に自動マスク", "Anonimizar antes de IA", "Vor KI-Analyse schwärzen"),

    # ==================== 洞察页与周期总结 ====================
    "dashboard_title": ("洞察", "洞察", None, "洞察", "Insights", "分析", "Resumen", "Übersicht"),
    "dashboard_mode_month": ("月度", "月度", None, "月度", "Month", "月間", "Mes", "Monat"),
    "dashboard_mode_year": ("年度", "年度", None, "年度", "Year", "年間", "Año", "Jahr"),
    "dashboard_mode_semester": ("学期", "學期", None, "學期", "Term", "学期", "Sem.", "Sem."),
    "dashboard_monthly_expense": ("本月支出", "本月支出", None, "本月支出", "Monthly Spending", "今月の支出", "Gasto mensual", "Monatsausgaben"),
    "dashboard_monthly_income": ("本月收入", "本月收入", None, "本月收入", "Income", "収入", "Ingresos", "Einnahmen"),
    "dashboard_net_balance": ("本月结余", "本月結餘", None, "本月結餘", "Net Balance", "収支", "Balance", "Saldo"),
    "dashboard_budget_remaining": ("预算剩余", "預算剩餘", None, "預算剩餘", "Budget Left", "予算残高", "Presupuesto rest.", "Restbudget"),
    "dashboard_budget_overspent": ("已超预算", "已超預算", None, "已超預算", "Over Budget", "予算超過", "Excedido", "Über Budget"),
    "dashboard_other_currencies_fmt": (
        "另含 %1$s（未计入主币种预算）",
        "另含 %1$s（未計入主幣種預算）",
        None,
        "另含 %1$s（未計入主幣別預算）",
        "Also %1$s (excluded from primary budget)",
        "他に %1$s（主通貨予算外）",
        "Además %1$s (fuera del presupuesto base)",
        "Zudem %1$s (nicht im Hauptbudget)",
    ),
    "dashboard_category_breakdown": ("消费构成", "消費構成", None, "消費結構", "By Category", "カテゴリ別", "Por categoría", "Nach Kategorie"),
    "dashboard_daily_trend": ("每日支出趋势", "每日支出趨勢", None, "每日支出趨勢", "Daily Trend", "日別支出推移", "Tendencia diaria", "Tagesverlauf"),
    "dashboard_latte_factor": ("高频小额 · 拿铁因子", "高頻小額 · 拿鐵因子", None, "高頻小額 · 拿鐵因子", "Small Frequent Spends", "ラテマネー分析", "Gastos hormiga", "Kleine Routine-Ausgaben"),
    "dashboard_forecast": ("月底结余预测", "月底結餘預測", None, "月底結餘預測", "Month-End Forecast", "月末残高予測", "Previsión fin de mes", "Monatsend-Prognose"),
    "dashboard_anomalies": ("大额异常提醒", "大額異常提醒", None, "大額異常提醒", "Unusual Large Spends", "高額支出アラート", "Gastos atípicos", "Auffällige Ausgaben"),
    "dashboard_category_budgets": ("分类子预算", "分類子預算", None, "分類子預算", "Category Budgets", "カテゴリ別予算", "Presupuestos por categoría", "Kategorie-Budgets"),
    "dashboard_savings_goals": ("攒钱心愿单", "儲錢心願單", None, "存錢心願單", "Savings Goals", "貯金目標", "Metas de ahorro", "Sparziele"),

    # ==================== 账单页与手动记账（含多货币） ====================
    "bills_title": ("账单", "賬單", None, "帳單", "Bills", "明細", "Gastos", "Belege"),
    "bills_add_title": ("记一笔", "記一筆", None, "記一筆", "Add Bill", "記帳する", "Nuevo gasto", "Neue Buchung"),
    "bills_edit_title": ("编辑账单", "編輯賬單", None, "編輯帳單", "Edit Bill", "明細を編集", "Editar gasto", "Buchung bearbeiten"),
    "bills_import_btn": ("导入账单", "匯入賬單", None, "匯入帳單", "Import", "インポート", "Importar", "Importieren"),
    "bills_import_limit_hint": (
        "最大支持上传 50MB 的账单文件（CSV / XLSX），解析完成后服务器即刻销毁原文件",
        "最大支援上載 50MB 的賬單檔案（CSV / XLSX），解析完成後伺服器即刻銷毀原檔案",
        None,
        "最大支援上傳 50MB 的帳單檔案（CSV / XLSX），解析完成後伺服器立即銷毀原檔",
        "Supports CSV/XLSX up to 50 MB; original file is immediately destroyed after parsing",
        "最大50MBのCSV/XLSXに対応。解析完了後、元ファイルは即座に削除されます",
        "Admite CSV/XLSX de hasta 50 MB; el archivo original se elimina tras procesarlo",
        "CSV/XLSX bis 50 MB; Originaldatei wird direkt nach dem Parsen gelöscht",
    ),
    "bills_search_hint": (
        "搜索商户、商品或备注…", "搜尋商戶、商品或備註…", None, "搜尋商家、商品或備註…",
        "Search merchant, item, or note…", "店舗・品目・メモを検索…", "Buscar comercio, artículo o nota…", "Händler, Artikel oder Notiz…",
    ),
    "bills_amount_label": ("金额", "金額", None, "金額", "Amount", "金額", "Importe", "Betrag"),
    "bills_amount_hint_2dec": ("0.00", "0.00", None, "0.00", "0.00", "0.00", "0.00", "0.00"),
    "bills_amount_hint_0dec": ("输入整数金额", "輸入整數金額", None, "輸入整數金額", "Whole amount", "整数を入力", "Importe entero", "Ganzzahl eingeben"),
    "bills_currency_label": ("币种", "幣種", None, "幣別", "Currency", "通貨", "Moneda", "Währung"),
    "bills_currency_default_tag": ("默认", "預設", None, "預設", "Default", "既定", "Base", "Std."),
    "bills_day_other_currencies_fmt": (
        "另 %1$s", "另 %1$s", None, "另 %1$s",
        "+ %1$s", "他 %1$s", "+ %1$s", "+ %1$s",
    ),
    "bills_empty": (
        "本月还没有账单记录", "本月還沒有賬單記錄", None, "本月還沒有帳單紀錄",
        "No bills this month yet", "今月の明細はまだありません", "Sin movimientos este mes", "Noch keine Buchungen",
    ),

    # ==================== 分账 / 规划 / AI / 更新弹窗 ====================
    "splits_title": ("分账", "分賬", None, "分帳", "Splits", "割り勘", "Dividir", "Teilen"),
    "splits_new_group": ("新建分账组", "新增分賬組", None, "新增分帳群組", "New Group", "グループ作成", "Nuevo grupo", "Neue Gruppe"),
    "splits_scan_receipt": ("拍小票", "拍收據", None, "拍收據", "Scan Receipt", "レシート撮影", "Escanear recibo", "Beleg scannen"),
    "splits_pick_screenshot": ("选外卖截图", "選外賣截圖", None, "選外送截圖", "Pick Screenshot", "画像を選択", "Elegir captura", "Screenshot wählen"),
    "splits_manual_add": ("手动记分账", "手動記分賬", None, "手動記分帳", "Manual Split", "手入力で追加", "Añadir manual", "Manuell teilen"),
    "splits_copy_plan": ("复制清账文案", "複製清賬文案", None, "複製清帳文案", "Copy Summary", "精算文をコピー", "Copiar resumen", "Plan kopieren"),
    "splits_settle_all": ("整组一键结清", "整組一鍵結清", None, "整組一鍵結清", "Settle All", "一括精算完了", "Saldar todo", "Alles ausgleichen"),
    "ai_title": ("AI 消费顾问", "AI 消費顧問", None, "AI 消費顧問", "AI Advisor", "AIアドバイザー", "Asesor IA", "KI-Berater"),
    "ai_generate_btn": ("生成消费分析", "生成消費分析", None, "產生消費分析", "Generate Report", "分析レポート作成", "Generar informe", "Bericht erstellen"),
    "ai_offline_btn": ("离线规则简报", "離線規則簡報", None, "離線規則簡報", "Offline Report", "オフライン簡報", "Informe sin conexión", "Offline-Bericht"),
    "ai_persona_gentle": ("温和鼓励", "溫和鼓勵", None, "溫和鼓勵", "Gentle", "やさしく", "Amable", "Ermutigend"),
    "ai_persona_rational": ("客观理性", "客觀理性", None, "客觀理性", "Rational", "客観的", "Racional", "Sachlich"),
    "ai_persona_roast": ("毒舌教练", "毒舌教練", None, "毒舌教練", "Roast", "辛口コーチ", "Directo", "Direkt"),
    "ai_persona_custom": ("自定义", "自訂", None, "自訂", "Custom", "カスタム", "Propio", "Eigener"),
    "update_new_version_title": ("发现新版本", "發現新版本", None, "發現新版本", "Update Available", "新しいバージョン", "Actualización disponible", "Update verfügbar"),
    "update_download_now": ("立即更新", "立即更新", None, "立即更新", "Update Now", "今すぐ更新", "Actualizar ahora", "Jetzt aktualisieren"),
    "update_later": ("稍后再说", "稍後再說", None, "稍後再說", "Later", "あとで", "Más tarde", "Später"),
    "notif_daily_title": ("记得记一笔哦", "記得記一筆哦", None, "記得記一筆喔", "Daily Ledger Reminder", "今日の支出を記録しましょう", "Recuerda registrar tus gastos", "Tägliche Buchungserinnerung"),
    "notif_daily_body": (
        "花 10 秒记下今天的消费，月底复盘更清楚",
        "花 10 秒記下今天的消費，月底覆盤更清楚",
        None,
        "花 10 秒記下今天的消費，月底復盤更清楚",
        "Take 10 seconds to log today's spending for a clearer month-end summary",
        "10秒で今日の支出を記録して、月末の振り返りをスッキリさせましょう",
        "Toma 10 segundos para anotar tus gastos de hoy",
        "Notiere in 10 Sekunden deine heutigen Ausgaben",
    ),
}


def escape_android_xml(text: str) -> str:
    """严格按 Android AAPT2 resources.xml 规则转义文本。"""
    out = (
        text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace('"', '\\"')
        .replace("\n", "\\n")
    )
    return out


def render_xml(locale_index: int, locale_tag: str) -> str:
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f'<!-- Auto-generated by scripts/generate_i18n_resources.py ({locale_tag}) -->',
        "<resources>",
    ]
    for key, values in ENTRIES.items():
        raw = values[locale_index]
        if raw is None:
            # zh-MO 默认复用 zh-HK
            raw = values[1]
        lines.append(f'    <string name="{key}">{escape_android_xml(raw)}</string>')
    lines.append("</resources>")
    lines.append("")
    return "\n".join(lines)


def main() -> None:
    ordered_locales = list(LOCALE_DIRS.keys())
    for idx, tag in enumerate(ordered_locales):
        target_dir = RES_DIR / LOCALE_DIRS[tag]
        target_dir.mkdir(parents=True, exist_ok=True)
        xml_content = render_xml(idx, tag)
        (target_dir / "strings.xml").write_text(xml_content, encoding="utf-8")
        print(f"Wrote {target_dir / 'strings.xml'} ({len(ENTRIES)} keys)")


if __name__ == "__main__":
    main()
