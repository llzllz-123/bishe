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
def test_api_auth_09_disabled_account_and_logout_revoke_jwt_immediately(api_url, admin_client, ephemeral_student):
    """API-AUTH-09 (P0-3): 管理员禁用账号后，不仅无法重登，且禁用前已签发的旧 JWT 立即 401 失效；退出登录亦实时吊销 JWT"""
    uid = ephemeral_student["userId"]
    uname = ephemeral_student["username"]
    existing_client = ephemeral_student["client"]

    # 禁用前旧 JWT 可正常访问 /auth/me（且不重签新 token）
    r_me_before = existing_client.get("/auth/me")
    assert r_me_before.status_code == 200 and r_me_before.json()["code"] == 200
    assert r_me_before.json()["data"].get("token") is None, "/auth/me 不应重复签发新 72h Token"

    r_dis = admin_client.patch(f"/admin/users/{uid}/status", json={"status": 0})
    assert r_dis.status_code == 200 and r_dis.json()["code"] == 200
    try:
        # 1. 已签发的旧 JWT 必须立即被拦截 (401)
        r_old_jwt = existing_client.get("/resumes/mine")
        assert r_old_jwt.status_code == 401, f"账号禁用后旧 JWT 仍然有效: {r_old_jwt.status_code}"

        # 2. 重新登录必须被拒绝
        r_login = requests.post(
            f"{api_url}/auth/login",
            json={"username": uname, "password": "TestPassword123"},
            timeout=15,
        )
        assert r_login.status_code != 200 or r_login.json()["code"] != 200, "被禁用账号竟然登录成功"
    finally:
        admin_client.patch(f"/admin/users/{uid}/status", json={"status": 1})

    # 3. 重新启用后登录并测试主动退出登录吊销 JWT
    r_re = requests.post(
        f"{api_url}/auth/login",
        json={"username": uname, "password": "TestPassword123"},
        timeout=15,
    )
    assert r_re.status_code == 200 and r_re.json()["code"] == 200
    fresh_client = ApiClient(api_url, r_re.json()["data"]["token"])
    assert fresh_client.post("/auth/logout").status_code == 200
    assert fresh_client.get("/resumes/mine").status_code == 401, "退出登录后 JWT 未立即吊销"


@pytest.mark.security
def test_sec_04_06_password_bcrypt_and_no_sensitive_leak(admin_client, student1_client, is_local_target):
    """SEC-04 / SEC-06 (P0-5): 数据库密码均为 BCrypt 哈希，接口不泄露 passwordHash / embeddingJson / sourceFilePath"""
    if is_local_target:
        out = run_local_sql("SELECT username, password_hash FROM sys_user;")
        rows = [line.split("\t") for line in out.splitlines() if "\t" in line]
        assert len(rows) >= 6
        for uname, phash in rows:
            assert phash.startswith("$2a$") or phash.startswith("$2b$"), f"账号 {uname} 密码非 BCrypt 哈希！"

    # 管理员用户列表 & 学生简历接口均不可返回密码哈希、原始大向量或服务器物理文件路径
    u_text = admin_client.get("/admin/users").text
    assert "$2a$" not in u_text and "$2b$" not in u_text, "用户列表接口泄露了密码哈希"
    assert "passwordHash" not in u_text, "用户列表序列化字段包含 passwordHash"
    r_mine = student1_client.get("/resumes/mine").json()["data"]
    assert all(x.get("embeddingJson") is None and "sourceFilePath" not in x for x in r_mine)
    if r_mine:
        prof = student1_client.get(f"/resumes/{r_mine[0]['id']}/profile").json()["data"]
        assert "sourceFilePath" not in prof["resume"], "人才画像泄露了服务器绝对路径 sourceFilePath"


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


@pytest.mark.security
def test_sec_07_hr_self_publish_and_unpublished_job_enum_blocked(
    api_url, hr_client, student1_client, anon_client, is_local_target
):
    """SEC-07 (P0-1 / P0-2): HR 不可自审上架待审核岗位(403)，未发布岗位对匿名和学生返回 404"""
    r_create = hr_client.post(
        "/jobs",
        json={
            "title": "自动化安全测试待审核岗位",
            "jobType": "CAMPUS",
            "categoryGroup": "互联网与IT技术",
            "category": "后端开发",
            "city": "广州",
            "salaryMin": 12,
            "salaryMax": 18,
            "degreeLevel": 2,
            "description": "自动化测试岗位职责",
            "requirements": "自动化测试岗位要求",
            "requiredSkills": ["Java", "Spring Boot"],
        },
    )
    assert r_create.status_code == 200 and r_create.json()["code"] == 200
    job_id = r_create.json()["data"]["job"]["id"]
    assert r_create.json()["data"]["job"]["status"] == "PENDING_REVIEW"

    try:
        # 1. HR 尝试直接 PATCH 为 PUBLISHED 必须 403
        r_bypass = hr_client.patch(f"/jobs/{job_id}/status", json={"status": "PUBLISHED"})
        bypass_code = r_bypass.status_code if r_bypass.status_code != 200 else r_bypass.json().get("code")
        assert bypass_code == 403, f"HR 绕过审核上架未拦截: {r_bypass.status_code} {r_bypass.text}"

        # 2. 匿名用户与学生无法通过 ID 枚举查看未发布岗位 (404)
        for client_label, cli in [("anon", anon_client), ("student1", student1_client)]:
            r_det = cli.get(f"/jobs/{job_id}")
            det_code = r_det.status_code if r_det.status_code != 200 else r_det.json().get("code")
            assert det_code == 404, f"{client_label} 越权查看待审岗位: {r_det.status_code} {r_det.text}"
    finally:
        if is_local_target:
            run_local_sql(f"DELETE FROM job_skill WHERE job_id={job_id}; DELETE FROM job WHERE id={job_id};")


@pytest.mark.security
def test_sec_08_config_bounds_error_handling_and_sync_logs_rbac(api_url, admin_client, student1_client, anon_client):
    """SEC-08 (P1-1 / P1-6.2): 配置防 Infinity/未知键、错误路径/坏 JSON 返回 400 非 500、学生禁查同步日志"""
    # 1. 非法配置值 Infinity / 未知键被拦截
    r_inf = admin_client.put("/admin/configs", json={"match.weight.semantic": "Infinity"})
    assert (r_inf.status_code if r_inf.status_code != 200 else r_inf.json().get("code")) == 400

    r_unk = admin_client.put("/admin/configs", json={"malicious.unknown.key": "123"})
    assert (r_unk.status_code if r_unk.status_code != 200 else r_unk.json().get("code")) == 400

    # 2. 畸形 JSON 与路径类型错误规范返回 400，绝不报 500
    r_bad_path = anon_client.get("/jobs/not_a_number")
    assert r_bad_path.status_code == 400, f"非法路径参数应为 400，实际 {r_bad_path.status_code}"

    r_bad_json = requests.post(
        f"{api_url}/auth/login",
        data="{invalid-json",
        headers={"Content-Type": "application/json"},
        timeout=10,
    )
    assert r_bad_json.status_code == 400, f"畸形 JSON 应为 400，实际 {r_bad_json.status_code}"

    # 3. 同步日志仅限 ADMIN/HR 访问
    r_stu_sync = student1_client.get("/sync/logs")
    assert r_stu_sync.status_code == 403, f"学生不应能查看系统同步日志: {r_stu_sync.status_code}"
