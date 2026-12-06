"""
第 6 节（HR 工作台、投递面试闭环、管理员看板/论文评测/联网同步/词典权重）+ 第 12 节数据一致性自动化测试
"""
import pytest

from conftest import run_local_sql


@pytest.mark.workflow
def test_api_hr_01_02_03_05_candidates_ranking_privacy_and_jd_parse(hr_client, student1_client):
    """API-HR-01 / 02 / 03 / 05: HR 多条件人才库检索、隐私公开开关隔离、按岗位候选人排序、JD 一键解析"""
    # 1. 多条件与同义词归一化技能检索（传入 SpringBoot 应自动对齐 Spring Boot 命中 student1）
    r_pool = hr_client.get(
        "/hr/candidates/search",
        params={"skills": "SpringBoot,MySQL", "skillMatchMode": "ALL", "minDegreeLevel": 2},
    )
    assert r_pool.status_code == 200 and r_pool.json()["code"] == 200
    pool_items = r_pool.json()["data"]["items"]
    assert any(c["candidateName"] == "李同学" for c in pool_items), "同义词 SpringBoot 检索未命中李同学"

    # 2. 隐私开关联动：学生将简历设为仅自己可见后，HR 请求详情返回 403；恢复公开后可查看
    student1_client.patch("/resumes/1/public", json={"isPublic": False})
    try:
        r_priv = hr_client.get("/resumes/1/profile")
        code = r_priv.status_code if r_priv.status_code != 200 else r_priv.json().get("code")
        assert code == 403, f"私密简历仍被 HR 查看: {r_priv.text}"
    finally:
        student1_client.patch("/resumes/1/public", json={"isPublic": True})

    # 3. 按岗位（Job 1）六维候选人排序
    r_rank = hr_client.get("/hr/jobs/1/candidates", params={"topN": 10})
    assert r_rank.status_code == 200 and r_rank.json()["code"] == 200
    ranked = r_rank.json()["data"]["items"]
    assert len(ranked) >= 3
    scores = [c["match"]["totalScore"] for c in ranked]
    assert scores == sorted(scores, reverse=True)

    # 4. JD 一键解析（支持真实 AI 或规则兜底）
    r_jd = hr_client.post(
        "/jobs/parse-jd",
        json={"rawText": "招聘数据分析师（校招），广州，本科，10-15K。职责：构建经营指标看板；要求：熟练掌握 SQL、Python、Excel、Tableau。"},
        timeout=60,
    )
    assert r_jd.status_code == 200 and r_jd.json()["code"] == 200
    draft = r_jd.json()["data"].get("draft") or {}
    extracted_skills = (draft.get("requiredSkills") or []) + (draft.get("preferredSkills") or [])
    assert len(extracted_skills) >= 2


@pytest.mark.workflow
def test_api_hr_04_job_publish_review_and_offline_sync(hr_client, admin_client, anon_client, is_local_target):
    """API-HR-04 / 第 12.2 节: 企业发岗 -> 管理员审核上架 -> 职位广场可见 -> 下架后实时隐藏"""
    payload = {
        "title": "自动化测试临时岗位-测试架构师",
        "categoryGroup": "互联网与IT技术",
        "category": "测试开发",
        "city": "广州",
        "district": "天河区",
        "jobType": "CAMPUS",
        "degreeLevel": 2,
        "expMinYears": 0,
        "expMaxYears": 1,
        "salaryMin": 12,
        "salaryMax": 18,
        "description": "负责自动化接口测试框架设计与质量门禁建设。",
        "requirements": "熟悉 Python、Pytest、Java、MySQL。",
        "requiredSkills": ["Python", "MySQL"],
        "preferredSkills": ["Docker"],
    }
    r_create = hr_client.post("/jobs", json=payload)
    assert r_create.status_code == 200 and r_create.json()["code"] == 200, f"发岗失败: {r_create.text}"
    created = r_create.json()["data"]
    job_id = created["job"]["id"] if isinstance(created, dict) and "job" in created else created["id"]

    try:
        # 管理员审核上架
        r_rev = admin_client.post(f"/admin/jobs/{job_id}/review", json={"approved": True, "reason": "自动化测试通过"})
        assert r_rev.status_code == 200 and r_rev.json()["code"] == 200

        # 职位广场实时可搜到
        r_found = anon_client.get("/jobs", params={"keyword": "自动化测试临时岗位-测试架构师", "page": 1, "size": 10})
        assert any(x["job"]["id"] == job_id for x in r_found.json()["data"]["records"])

        # HR 下架岗位后职位广场实时隐藏
        r_off = hr_client.patch(f"/jobs/{job_id}/status", json={"status": "OFFLINE"})
        assert r_off.status_code == 200 and r_off.json()["code"] == 200
        r_after = anon_client.get("/jobs", params={"keyword": "自动化测试临时岗位-测试架构师", "page": 1, "size": 10})
        assert all(x["job"]["id"] != job_id for x in r_after.json()["data"]["records"])
    finally:
        if is_local_target:
            run_local_sql(
                f"DELETE FROM job_skill WHERE job_id={job_id};"
                f"DELETE FROM match_result WHERE job_id={job_id};"
                f"DELETE FROM job WHERE id={job_id};"
            )


@pytest.mark.workflow
def test_api_app_01_02_03_full_application_interview_closed_loop(student1_client, hr_client, is_local_target):
    """API-APP-01 / 02 / 03: 投递 -> 防重复 -> HR 初筛 -> 邀请面试 -> 学生确认 -> HR 发 Offer 完整闭环"""
    mine = student1_client.get("/applications/mine").json()["data"]
    already_applied = {a["jobId"] for a in mine["applications"]}

    # 选一个 hr_gz 名下且 student1 未投递的在招岗位（避开 Job 1 保持首页演示）
    hr_jobs = hr_client.get("/jobs/mine").json()["data"]
    target_job_id = None
    for raw_j in hr_jobs:
        j = raw_j["job"] if isinstance(raw_j, dict) and "job" in raw_j else raw_j
        if j["status"] == "PUBLISHED" and j["id"] not in already_applied and j["id"] != 1:
            target_job_id = j["id"]
            break
    assert target_job_id is not None

    app_id = None
    try:
        # 1. 学生一键投递
        r_apply = student1_client.post("/applications", json={"jobId": target_job_id})
        assert r_apply.status_code == 200 and r_apply.json()["code"] == 200
        app_data = r_apply.json()["data"]
        app_id = app_data["id"]
        assert app_data["status"] == "PENDING"
        assert float(app_data["matchScoreSnapshot"]) > 0

        # 2. 防重复投递
        r_dup = student1_client.post("/applications", json={"jobId": target_job_id})
        assert r_dup.status_code == 400 or r_dup.json()["code"] != 200

        # 3. HR 初筛列表按匹配分降序
        hr_list = hr_client.get("/applications/hr", params={"sortBy": "score"}).json()["data"]["items"]
        scores = [float(x.get("matchScoreSnapshot") or 0) for x in hr_list]
        assert scores == sorted(scores, reverse=True)

        # 4. HR 流转：PENDING -> SCREENED -> INTERVIEW
        r_scr = hr_client.patch(f"/applications/{app_id}/status", json={"status": "SCREENED", "hrRemark": "自动化初筛通过"})
        assert r_scr.json()["data"]["status"] == "SCREENED"

        r_int = hr_client.patch(
            f"/applications/{app_id}/status",
            json={
                "status": "INTERVIEW",
                "interviewTime": "2026-12-18 15:00:00",
                "interviewLocation": "腾讯会议 123-456-789",
                "interviewNote": "请准备项目介绍",
            },
        )
        assert r_int.json()["data"]["status"] == "INTERVIEW"

        # 5. 学生确认面试
        r_conf = student1_client.post(
            f"/applications/{app_id}/confirm-interview",
            json={"confirmStatus": "CONFIRMED", "note": "准时参加"},
        )
        assert r_conf.json()["data"]["studentConfirmStatus"] == "CONFIRMED"
        assert r_conf.json()["data"]["interviewLocation"] == "腾讯会议 123-456-789"

        # 6. HR 发送 Offer
        r_off = hr_client.patch(f"/applications/{app_id}/status", json={"status": "OFFER", "hrRemark": "自动化录用测试"})
        assert r_off.json()["data"]["status"] == "OFFER"
        assert len(r_off.json()["data"]["timeline"]) >= 5
    finally:
        if app_id and is_local_target:
            run_local_sql(
                f"DELETE FROM job_application WHERE id={app_id};"
                f"UPDATE job SET apply_count = GREATEST(0, apply_count - 1) WHERE id={target_job_id};"
            )


@pytest.mark.workflow
def test_api_adm_01_02_03_analytics_benchmark_and_sync(admin_client):
    """API-ADM-01 / 02 / 03: 管理员 ECharts 数据看板、四策略论文算法对照评测、全行业联网同步日志"""
    # 1. ECharts 数据看板
    ana = admin_client.get("/admin/analytics").json()["data"]
    assert ana["kpis"]["publishedJobCount"] >= 60
    assert len(ana["industryDistribution"]) >= 10
    assert len(ana["topDemandSkills"]) >= 8
    assert len(ana["conversionFunnel"]) == 6
    assert "totalTasks" in ana["parseMonitor"]

    # 2. 论文四策略对照与消融实验
    ev = admin_client.post("/admin/eval/run", timeout=60).json()["data"]
    assert ev["evaluatedResumes"] == 6
    assert ev["evaluatedJobs"] >= 60
    by_code = {s["code"]: s for s in ev["strategies"]}
    assert set(by_code.keys()) == {"KEYWORD_ONLY", "VECTOR_ONLY", "WEIGHTED_NO_CONSTRAINT", "OURS_SIX_DIM_HYBRID"}
    ours = by_code["OURS_SIX_DIM_HYBRID"]
    assert ours["ndcgAt5"] >= by_code["KEYWORD_ONLY"]["ndcgAt5"]
    assert ours["ndcgAt5"] >= by_code["VECTOR_ONLY"]["ndcgAt5"]
    assert ours["ndcgAt5"] >= by_code["WEIGHTED_NO_CONSTRAINT"]["ndcgAt5"]
    assert ours["p95LatencyMs"] < 50.0, f"精排 P95 耗时偏高: {ours['p95LatencyMs']}ms"

    # 3. 联网同步总览与日志
    sync_info = admin_client.get("/sync/logs").json()["data"]
    assert "sourceCounts" in sync_info and "logs" in sync_info
