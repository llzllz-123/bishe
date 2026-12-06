"""
第 3 节（账号、权限与隐私隔离）+ 第 7.3 节（Token 鉴权）+ 第 9.4/9.6/9.9 节（越权/密码哈希/防泄露）自动化测试
"""
import concurrent.futures
import uuid

import pytest
import requests

from conftest import ApiClient, run_local_sql


@pytest.mark.auth
def test_api_auth_01_02_03_register_duplicate_and_validation(api_url, is_local_target):
    """API-AUTH-01 / 02 / 03: 正常注册、重复注册拦截、非法参数校验"""
    # 参数校验：空用户名/超短密码
    r_bad = requests.post(f"{api_url}/auth/register", json={"username": "", "password": "12"}, timeout=15)
    assert r_bad.status_code in (400, 422) or r_bad.json().get("code") != 200

    uname = f"regtest_{uuid.uuid4().hex[:8]}"
    created_uid = None
    try:
        r_ok = requests.post(
            f"{api_url}/auth/register",
            json={
                "username": uname,
                "password": "Password123",
                "realName": "注册测试员",
                "role": "STUDENT",
                "email": f"{uname}@test.cn",
            },
            timeout=15,
        )
        assert r_ok.status_code == 200 and r_ok.json()["code"] == 200
        data = r_ok.json()["data"]
        created_uid = data["userId"]
        assert data["role"] == "STUDENT"
        assert data.get("token")

        # 重复注册同一账号应拦截
        r_dup = requests.post(
            f"{api_url}/auth/register",
            json={"username": uname, "password": "Password123", "realName": "重复", "role": "STUDENT"},
            timeout=15,
        )
        assert r_dup.status_code == 400 or r_dup.json().get("code") != 200

        # 不允许公开注册成 ADMIN
        r_adm = requests.post(
            f"{api_url}/auth/register",
            json={"username": f"adm_{uname}", "password": "Password123", "realName": "伪造管理员", "role": "ADMIN"},
            timeout=15,
        )
        if r_adm.status_code == 200 and r_adm.json().get("code") == 200:
            # 若后端自动降级为 STUDENT 也安全，绝不能是 ADMIN
            assert r_adm.json()["data"]["role"] != "ADMIN"
            if is_local_target:
                run_local_sql(f"DELETE FROM sys_user WHERE id={r_adm.json()['data']['userId']};")
    finally:
        if created_uid and is_local_target:
            run_local_sql(f"DELETE FROM sys_user WHERE id={created_uid};")


@pytest.mark.auth
def test_api_auth_04_05_login_and_no_user_enumeration(api_url):
    """API-AUTH-04 / 05: 错误密码与不存在账号返回一致模糊提示，不泄露账号是否存在"""
    r_wrong_pw = requests.post(f"{api_url}/auth/login", json={"username": "student1", "password": "wrong_password_999"}, timeout=15)
    r_no_user = requests.post(f"{api_url}/auth/login", json={"username": "no_such_user_xyz_888", "password": "wrong_password_999"}, timeout=15)

    assert r_wrong_pw.status_code != 200 or r_wrong_pw.json()["code"] != 200
    assert r_no_user.status_code != 200 or r_no_user.json()["code"] != 200
    msg1 = r_wrong_pw.json().get("message", "")
    msg2 = r_no_user.json().get("message", "")
    assert msg1 == msg2, f"登录失败提示泄露账号存在性: {msg1!r} vs {msg2!r}"


@pytest.mark.auth
def test_api_auth_06_unauthenticated_and_forged_token(api_url, anon_client):
    """API-AUTH-06: 未登录 / 伪造 Token 调用受保护接口返回 401"""
    protected = [
        ("GET", "/resumes/mine"),
        ("GET", "/resume-tasks"),
        ("GET", "/match/recommendations"),
        ("GET", "/applications/mine"),
        ("GET", "/admin/analytics"),
    ]
    for method, path in protected:
        r = anon_client.request(method, path)
        assert r.status_code == 401, f"未登录访问 {path} 应为 401，实际 {r.status_code}"

    forged = ApiClient(api_url, "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhZG1pbiIsInJvbGUiOiJBRE1JTiJ9.invalid_signature")
    r_forged = forged.get("/admin/analytics")
    assert r_forged.status_code == 401, f"伪造 JWT 应被拒绝(401)，实际 {r_forged.status_code}"


@pytest.mark.auth
@pytest.mark.security
def test_api_auth_07_10_rbac_and_strict_student_privacy_isolation(student1_client, student2_client, hr_client, admin_client):
    """API-AUTH-07 / 10 (IDOR & 隐私隔离): 学生仅能看本人简历与解析任务，越权全部 403"""
    # 1. 学生只能看本人简历
    r1 = student1_client.get("/resumes/mine").json()["data"]
    r2 = student2_client.get("/resumes/mine").json()["data"]
    assert len(r1) >= 1 and all(x["candidateName"] == "李同学" for x in r1)
    assert len(r2) >= 1 and all(x["candidateName"] == "张雨桐" for x in r2)

    # 2. 学生解析任务严格隔离（不可看到其他学生或管理员的基准任务）
    t1 = student1_client.get("/resume-tasks").json()["data"]
    t2 = student2_client.get("/resume-tasks").json()["data"]
    ta = admin_client.get("/resume-tasks").json()["data"]
    admin_task_ids = [t["id"] for t in ta]
    s1_task_ids = {t["id"] for t in t1}
    assert all(tid not in s1_task_ids for tid in admin_task_ids), "student1 不得看到管理员基准任务"
    assert len(t2) == 0

    # 3. 跨用户任务越权操作全部 403
    if admin_task_ids:
        other_tid = admin_task_ids[0]
        assert student1_client.get(f"/resume-tasks/{other_tid}").status_code in (200, 403)
        if student1_client.get(f"/resume-tasks/{other_tid}").status_code == 200:
            assert student1_client.get(f"/resume-tasks/{other_tid}").json()["code"] == 403
        assert student1_client.get(f"/resume-tasks/{other_tid}/file").status_code == 403 or student1_client.get(f"/resume-tasks/{other_tid}/file").json().get("code") == 403
        assert student1_client.delete(f"/resume-tasks/{other_tid}").status_code == 403 or student1_client.delete(f"/resume-tasks/{other_tid}").json().get("code") == 403

    # 4. 学生越权访问另一学生简历（ID=2 即使 is_public=1 也必须对其他学生 403）
    other_rid = r2[0]["id"]
    for resp in [
        student1_client.get(f"/resumes/{other_rid}/profile"),
        student1_client.post(f"/resumes/{other_rid}/rebuild-profile"),
        student1_client.patch(f"/resumes/{other_rid}/public", json={"isPublic": False}),
        student1_client.delete(f"/resumes/{other_rid}"),
        student1_client.get("/match/recommendations", params={"resumeId": other_rid}),
        student1_client.get("/match/pair", params={"resumeId": other_rid, "jobId": 1}),
        student1_client.get("/advice/history", params={"resumeId": other_rid}),
        student1_client.post("/advice/generate", json={"resumeId": other_rid, "jobId": 1}),
        student1_client.post("/sync/by-resume", json={"resumeId": other_rid}),
    ]:
        code = resp.status_code if resp.status_code != 200 else resp.json().get("code")
        assert code == 403, f"跨学生越权未拦截: {resp.url} -> status={resp.status_code}, body={resp.text[:200]}"

    # 5. 角色越权：学生不可访 HR/Admin，HR 不可访 Admin/学生解析任务/简历重建
    for resp in [
        student1_client.get("/hr/candidates/search"),
        student1_client.get("/applications/hr"),
        student1_client.get("/admin/analytics"),
        hr_client.get("/admin/analytics"),
        hr_client.post("/admin/eval/run"),
        hr_client.get("/resume-tasks"),
        hr_client.post(f"/resumes/{r1[0]['id']}/rebuild-profile"),
    ]:
        assert resp.status_code == 403, f"角色越权未拦截(期望403): {resp.url} -> {resp.status_code}"


@pytest.mark.auth
def test_api_auth_08_multi_session_concurrent_requests(api_url, student1_session):
    """API-AUTH-08: 同一账号多端并发请求状态稳定无错乱"""
    token = student1_session["token"]

    def hit(_):
        c = ApiClient(api_url, token)
        r = c.get("/resumes/mine")
        return r.status_code, r.json()["data"][0]["candidateName"]

    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as ex:
        results = list(ex.map(hit, range(12)))
    assert all(st == 200 and name == "李同学" for st, name in results)


@pytest.mark.auth
def test_api_auth_09_disabled_account_blocked(api_url, admin_client, ephemeral_student):
    """API-AUTH-09: 管理员禁用账号后，该账号无法登录"""
    uid = ephemeral_student["userId"]
    uname = ephemeral_student["username"]

    r_dis = admin_client.patch(f"/admin/users/{uid}/status", json={"status": 0})
    assert r_dis.status_code == 200 and r_dis.json()["code"] == 200
    try:
        r_login = requests.post(
            f"{api_url}/auth/login",
            json={"username": uname, "password": "TestPassword123"},
            timeout=15,
        )
        assert r_login.status_code != 200 or r_login.json()["code"] != 200, "被禁用账号竟然登录成功"
    finally:
        admin_client.patch(f"/admin/users/{uid}/status", json={"status": 1})


@pytest.mark.security
def test_sec_04_06_password_bcrypt_and_no_sensitive_leak(admin_client, student1_client, is_local_target):
    """SEC-04 / SEC-06: 数据库密码均为 BCrypt 哈希，且接口不泄露 passwordHash/embeddingJson"""
    if is_local_target:
        out = run_local_sql("SELECT username, password_hash FROM sys_user;")
        rows = [line.split("\t") for line in out.splitlines() if "\t" in line]
        assert len(rows) >= 6
        for uname, phash in rows:
            assert phash.startswith("$2a$") or phash.startswith("$2b$"), f"账号 {uname} 密码非 BCrypt 哈希！"

    # 管理员用户列表 & 学生简历接口均不可返回密码哈希或原始大向量
    u_text = admin_client.get("/admin/users").text
    assert "$2a$" not in u_text and "$2b$" not in u_text, "用户列表接口泄露了密码哈希"
    r_mine = student1_client.get("/resumes/mine").json()["data"]
    assert all(x.get("embeddingJson") is None for x in r_mine)


@pytest.mark.security
def test_sec_05_login_brute_force_rate_limit(api_url):
    """SEC-05 (清单 9.7): 同一账号连续多次密码错误触发 Redis 临时锁定保护(429)"""
    probe_user = f"bruteforce_probe_{uuid.uuid4().hex[:8]}"
    locked = False
    for _ in range(7):
        r = requests.post(
            f"{api_url}/auth/login",
            json={"username": probe_user, "password": "wrong_password_123"},
            timeout=10,
        )
        code = r.status_code if r.status_code != 200 else r.json().get("code")
        if code == 429 or "锁定" in r.text:
            locked = True
            break
    assert locked, "连续 7 次密码错误未触发防暴力破解锁定保护"
