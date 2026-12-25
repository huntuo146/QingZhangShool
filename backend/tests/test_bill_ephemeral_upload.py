"""测试账单 50MB 上传上限、流式解析与服务器分析完即焚机制。"""

from __future__ import annotations

import io
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from openpyxl import Workbook

from app.api import ai as ai_api
from app.api import bills as bills_api
from app.services import ephemeral_upload


def _sample_csv_bytes() -> bytes:
    return (
        "微信支付账单明细\n"
        "微信昵称：[测试同学]\n"
        "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注\n"
        "2026-12-01 12:15:00,商户消费,一食堂二楼,黄焖鸡米饭,支出,¥18.50,零钱,支付成功,420000001,M001,午饭\n"
    ).encode("utf-8-sig")


def _sample_xlsx_bytes() -> bytes:
    wb = Workbook()
    ws = wb.active
    ws.append(["微信支付账单明细"])
    ws.append(["交易时间", "交易对方", "商品", "收/支", "金额(元)", "当前状态", "交易单号"])
    ws.append(["2026-12-02 18:20:00", "校门口水果店", "草莓一盒", "支出", "24.80", "支付成功", "420000002"])
    buf = io.BytesIO()
    wb.save(buf)
    wb.close()
    return buf.getvalue()


def test_bill_upload_limit_constants_are_50mb() -> None:
    expected = 50 * 1024 * 1024
    assert ephemeral_upload.MAX_BILL_UPLOAD_MB == 50
    assert ephemeral_upload.MAX_BILL_UPLOAD_BYTES == expected
    assert bills_api.MAX_UPLOAD_BYTES == expected
    assert ai_api.MAX_FILE_BYTES == expected


def test_bills_import_burns_temp_file_on_success_and_error(
    client: TestClient,
    auth_headers: dict[str, str],
    tmp_path: Path,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    upload_dir = tmp_path / "ephemeral_uploads"
    upload_dir.mkdir()
    observed_paths: list[Path] = []
    real_parse = bills_api.parse_bill_path

    def spy_parse(filename: str, file_path: Path):
        assert file_path.exists()
        observed_paths.append(file_path)
        return real_parse(filename, file_path)

    monkeypatch.setattr(bills_api, "parse_bill_path", spy_parse)

    real_ctx = ephemeral_upload.ephemeral_bill_upload

    def routed_ctx(upload_file, *, max_bytes=ephemeral_upload.MAX_BILL_UPLOAD_BYTES):
        return real_ctx(upload_file, max_bytes=max_bytes, temp_dir=upload_dir)

    monkeypatch.setattr(bills_api, "ephemeral_bill_upload", routed_ctx)

    # 1) 正常 CSV 导入后临时文件即刻销毁
    ok = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("wechat.csv", io.BytesIO(_sample_csv_bytes()), "text/csv")},
    )
    assert ok.status_code == 200
    assert ok.json()["imported_count"] == 1
    assert len(observed_paths) == 1
    assert not observed_paths[0].exists()
    assert list(upload_dir.iterdir()) == []

    # 2) 正常 XLSX 导入后（含 openpyxl 句柄关闭）临时文件即刻销毁
    ok_xlsx = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={
            "file": (
                "wechat.xlsx",
                io.BytesIO(_sample_xlsx_bytes()),
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
        },
    )
    assert ok_xlsx.status_code == 200
    assert ok_xlsx.json()["imported_count"] == 1
    assert len(observed_paths) == 2
    assert not observed_paths[1].exists()
    assert list(upload_dir.iterdir()) == []

    # 3) 解析失败（坏表头）同样立即销毁临时文件
    bad = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("broken.csv", io.BytesIO(b"a,b,c\n1,2,3\n"), "text/csv")},
    )
    assert bad.status_code == 400
    assert len(observed_paths) == 3
    assert not observed_paths[2].exists()
    assert list(upload_dir.iterdir()) == []

    # 4) 超限文件拒绝且零残留（通过小上限验证流式中止逻辑）
    monkeypatch.setattr(bills_api, "MAX_UPLOAD_BYTES", 64)
    too_large = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("large.csv", io.BytesIO(_sample_csv_bytes()), "text/csv")},
    )
    assert too_large.status_code == 400
    assert "超过" in too_large.json()["detail"]
    assert list(upload_dir.iterdir()) == []


def test_ai_file_endpoints_burn_temp_file_before_llm_and_on_error(
    client: TestClient,
    auth_headers: dict[str, str],
    tmp_path: Path,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    upload_dir = tmp_path / "ephemeral_ai_uploads"
    upload_dir.mkdir()
    observed_paths: list[Path] = []
    real_desensitize = ai_api.desensitize_bill_path

    def spy_desensitize(filename: str, file_path: Path, *args, **kwargs):
        assert file_path.exists()
        observed_paths.append(file_path)
        return real_desensitize(filename, file_path, *args, **kwargs)

    monkeypatch.setattr(ai_api, "desensitize_bill_path", spy_desensitize)

    real_async_ctx = ephemeral_upload.async_ephemeral_bill_upload

    def routed_async_ctx(upload_file, *, max_bytes=ephemeral_upload.MAX_BILL_UPLOAD_BYTES):
        return real_async_ctx(upload_file, max_bytes=max_bytes, temp_dir=upload_dir)

    monkeypatch.setattr(ai_api, "async_ephemeral_bill_upload", routed_async_ctx)

    # 1) 脱敏预览完成后即焚
    preview = client.post(
        "/api/v1/ai/desensitize-file",
        headers=auth_headers,
        files={"file": ("wechat.csv", io.BytesIO(_sample_csv_bytes()), "text/csv")},
    )
    assert preview.status_code == 200
    assert preview.json()["total_rows"] == 1
    assert len(observed_paths) == 1
    assert not observed_paths[0].exists()
    assert list(upload_dir.iterdir()) == []

    # 2) 文件分析：验证在生成报告前临时文件就已经即刻销毁
    def spy_offline_report(*args, **kwargs):
        assert list(upload_dir.iterdir()) == []
        assert observed_paths and not observed_paths[-1].exists()
        return "## 离线分析报告\n\n测试通过"

    monkeypatch.setattr(ai_api, "build_offline_fallback_report", spy_offline_report)
    analyzed = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        data={"persona": "rational", "use_offline_fallback": "true"},
        files={"file": ("wechat.csv", io.BytesIO(_sample_csv_bytes()), "text/csv")},
    )
    assert analyzed.status_code == 200
    assert len(observed_paths) == 2
    assert not observed_paths[1].exists()
    assert list(upload_dir.iterdir()) == []

    # 3) 超限时拒绝并即焚
    monkeypatch.setattr(ai_api, "MAX_FILE_BYTES", 64)
    oversized = client.post(
        "/api/v1/ai/desensitize-file",
        headers=auth_headers,
        files={"file": ("oversized.csv", io.BytesIO(_sample_csv_bytes()), "text/csv")},
    )
    assert oversized.status_code == 400
    assert "超过" in oversized.json()["detail"]
    assert list(upload_dir.iterdir()) == []
