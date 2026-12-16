"""
第 4 节（简历上传、魔数校验、异步解析、OCR、本地脱敏与任务清理）+ 第 7.6 / 9.5 节自动化测试
"""
import io
import pathlib

import fitz  # PyMuPDF
import pytest

from conftest import TEST_RESUMES_DIR, wait_until


def _make_blank_pdf_bytes() -> bytes:
    doc = fitz.open()
    doc.new_page()
    data = doc.tobytes()
    doc.close()
    return data


def _make_english_resume_pdf_bytes() -> bytes:
    doc = fitz.open()
    page = doc.new_page()
    text = (
        "Alex Chen\n"
        "Phone: 138-9900-1122 | Email: alex.chen@example.com\n"
        "Target Role: Backend Java Engineer | City: Shenzhen | Expected: 15-22K\n\n"
        "Education:\n"
        "South China University of Technology - B.S. Computer Science (2022 - 2026)\n\n"
        "Skills:\n"
        "Java, Spring Boot, MySQL, Redis, Docker, Git, RESTful API\n\n"
        "Projects:\n"
        "Distributed Order Service (Backend Developer): Built high-throughput order pipeline using Spring Boot, "
        "MySQL, and Redis caching, reducing p95 API latency by 45% under 1200 QPS load tests.\n"
    )
    page.insert_text((50, 60), text, fontsize=11)
    data = doc.tobytes()
    doc.close()
    return data


@pytest.mark.parse
@pytest.mark.security
def test_api_parse_05_06_07_reject_spoofed_corrupt_and_unsupported_files(ephemeral_student):
    """API-PARSE-05 / 06 / 07: 空文件、改后缀假 PDF、.exe/.zip、双后缀伪装均规范拒绝且不报 500"""
    c = ephemeral_student["client"]
    bad_files = [
        ("empty.pdf", b"", "application/pdf"),
        ("fake_as_pdf.pdf", b"MZ\x90\x00not a real pdf binary payload", "application/pdf"),
        ("fake_as_docx.docx", b"<html><body>not a zip docx</body></html>", "application/octet-stream"),
        ("malware.exe", b"MZ\x90\x00\x03\x00\x00\x00executable", "application/octet-stream"),
        ("archive.zip", b"PK\x03\x04\x14\x00zipfile", "application/zip"),
        ("shell.php.pdf", b"<?php echo 1; ?>fake pdf header", "application/pdf"),
        ("resume.webp", b"RIFF\x24\x00\x00\x00WEBPfake", "image/webp"),
    ]
    for fname, content, mime in bad_files:
        r = c.post("/resume-tasks/upload", files={"file": (fname, io.BytesIO(content), mime)})
        assert r.status_code != 500, f"上传非法文件 {fname} 触发 500: {r.text}"
        is_rejected = (r.status_code in (400, 413, 415)) or (r.json().get("code") != 200)
        assert is_rejected, f"非法文件 {fname} 未被拦截: status={r.status_code}, body={r.text}"


@pytest.mark.parse
def test_api_parse_01_04_08_09_end_to_end_parse_desensitize_and_delete(ephemeral_student):
    """API-PARSE-01 / 04 / 08 / 09: 上传真实 PDF -> 异步解析 -> 脱敏防泄露 -> 查询详情 -> 删除清理"""
    c = ephemeral_student["client"]
    pdf_bytes = _make_english_resume_pdf_bytes()

    r_up = c.post(
        "/resume-tasks/upload",
        files={"file": ("alex_chen_backend_en.pdf", io.BytesIO(pdf_bytes), "application/pdf")},
    )
    assert r_up.status_code == 200 and r_up.json()["code"] == 200, f"上传失败: {r_up.text}"
    task_id = r_up.json()["data"]["id"]

    # 轮询直至异步解析结束
    def poll_done():
        d = c.get(f"/resume-tasks/{task_id}").json()["data"]
        if d["status"] in ("WAITING_CONFIRM", "COMPLETED", "FAILED"):
            return d
        return None

    detail = wait_until(poll_done, timeout_sec=60.0, interval_sec=1.2)
    assert detail is not None, "异步解析超时"
    assert detail["status"] == "WAITING_CONFIRM", f"解析失败: {detail.get('errorMessage')}"

    # 核心脱敏断言：发给 AI 的文本绝不能含明文手机/邮箱，必须含占位符
    desens = detail.get("desensitizedText") or ""
    assert "138-9900-1122" not in desens, "脱敏文本泄露了连字符手机号！"
    assert "alex.chen@example.com" not in desens, "脱敏文本泄露了邮箱！"
    assert "[PHONE_1]" in desens and "[EMAIL_1]" in desens

    # 结构化草稿字段提取断言
    draft = detail.get("extractedDraft") or {}
    assert draft.get("candidateName"), "未抽取到候选人姓名"
    assert len(draft.get("skills") or []) >= 3, f"抽取技能偏少: {draft.get('skills')}"

    # 本人可凭 Bearer Header 预览原文件，但 URL ?token= 鉴权已被禁用（P0-4 安全加固）
    r_file = c.get(f"/resume-tasks/{task_id}/file")
    assert r_file.status_code == 200 and r_file.content.startswith(b"%PDF")

    import requests as _req
    r_url_tok = _req.get(
        f"{c.base_url}/resume-tasks/{task_id}/file",
        params={"token": c.token},
        timeout=10,
    )
    assert r_url_tok.status_code == 401, f"URL query token 不应允许鉴权，实际 status={r_url_tok.status_code}"

    # 确认入库生成人才画像
    r_conf = c.post(f"/resume-tasks/{task_id}/confirm", json=draft)
    assert r_conf.status_code == 200 and r_conf.json()["code"] == 200
    profile = r_conf.json()["data"]
    assert profile["resume"]["id"] > 0
    assert len(profile["skills"]) >= 3

    # 删除解析任务
    r_del = c.delete(f"/resume-tasks/{task_id}")
    assert r_del.status_code == 200 and r_del.json()["code"] == 200
    remaining = c.get("/resume-tasks").json()["data"]
    assert all(t["id"] != task_id for t in remaining)


@pytest.mark.parse
def test_api_parse_02_03_docx_and_blank_pdf_handling(ephemeral_student):
    """API-PARSE-02 / 05: 验证真实 DOCX 表格简历解析及空白 PDF 安全容错"""
    c = ephemeral_student["client"]

    # 1. 空白 PDF 不崩溃
    r_blank = c.post(
        "/resume-tasks/upload",
        files={"file": ("blank.pdf", io.BytesIO(_make_blank_pdf_bytes()), "application/pdf")},
    )
    assert r_blank.status_code != 500
    if r_blank.status_code == 200 and r_blank.json().get("code") == 200:
        bid = r_blank.json()["data"]["id"]
        done = wait_until(
            lambda: (d := c.get(f"/resume-tasks/{bid}").json()["data"])
            if c.get(f"/resume-tasks/{bid}").json()["data"]["status"] in ("WAITING_CONFIRM", "FAILED")
            else None,
            timeout_sec=35.0,
        )
        assert done is not None and done["status"] in ("FAILED", "WAITING_CONFIRM")
        c.delete(f"/resume-tasks/{bid}")

    # 2. 若本地存在 DOCX 实测简历，验证表格提取成功
    docx_sample = TEST_RESUMES_DIR / "02_苏婉清_财务会计与审计_Word表格.docx"
    if not docx_sample.exists():
        pytest.skip("未找到本地表格 DOCX 样例")

    with docx_sample.open("rb") as f:
        r_docx = c.post(
            "/resume-tasks/upload",
            files={"file": (docx_sample.name, f, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")},
        )
    assert r_docx.status_code == 200 and r_docx.json()["code"] == 200
    tid = r_docx.json()["data"]["id"]
    try:
        done = wait_until(
            lambda: (d := c.get(f"/resume-tasks/{tid}").json()["data"])
            if c.get(f"/resume-tasks/{tid}").json()["data"]["status"] in ("WAITING_CONFIRM", "FAILED")
            else None,
            timeout_sec=60.0,
        )
        assert done is not None and done["status"] == "WAITING_CONFIRM", f"DOCX 解析失败: {done}"
        assert "[PHONE_1]" in (done.get("desensitizedText") or "")
        assert done["extractedDraft"]["candidateName"] == "苏婉清"
    finally:
        c.delete(f"/resume-tasks/{tid}")
