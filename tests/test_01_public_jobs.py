"""
第 2 节（公开部分职位广场）+ 第 7 节（公开接口边界）+ 第 12.5 节（分类与技能完整性）自动化测试
"""
import pytest


@pytest.mark.public
def test_api_pub_01_health_and_homepage_jobs(anon_client):
    """API-PUB-01: 健康检查与首页岗位列表正常返回"""
    h = anon_client.get("/health")
    assert h.status_code == 200
    hbody = h.json()
    assert hbody["code"] == 200 and hbody["data"]["status"] == "UP"

    r = anon_client.get("/jobs", params={"page": 1, "size": 12})
    assert r.status_code == 200
    body = r.json()
    assert body["code"] == 200
    data = body["data"]
    assert data["total"] >= 50, f"全行业在招岗位数异常偏少: {data['total']}"
    assert 1 <= len(data["records"]) <= 12


@pytest.mark.public
def test_api_pub_02_keyword_search_and_empty_restore(anon_client):
    """API-PUB-02 / 04: 关键词搜索返回匹配结果，空搜索恢复全量"""
    all_total = anon_client.get("/jobs", params={"page": 1, "size": 10}).json()["data"]["total"]

    r_java = anon_client.get("/jobs", params={"keyword": "Java", "page": 1, "size": 50})
    assert r_java.status_code == 200
    java_records = r_java.json()["data"]["records"]
    assert len(java_records) >= 1, "搜索 Java 应至少命中 1 个岗位"

    # 附录 B D1 严格断言：搜索 Java 不得混入仅有 JavaScript 而无 Java 的纯前端岗位
    pure_js = []
    for item in java_records:
        j = item["job"]
        text = f"{j.get('title', '')} {j.get('requirements', '')} {j.get('description', '')}".lower()
        all_sk = (item.get("requiredSkills") or []) + (item.get("preferredSkills") or [])
        skills = [s.get("normalizedName", "").lower() for s in all_sk]
        import re as _re
        has_real_java = ("java" in skills) or bool(_re.search(r"(^|[^a-z0-9])java([^a-z0-9]|$)", text))
        if not has_real_java:
            pure_js.append(j["title"])
    assert len(pure_js) == 0, f"搜索 Java 混入了非 Java 岗位(D1 回归失败): {pure_js}"

    r_empty = anon_client.get("/jobs", params={"keyword": "", "page": 1, "size": 10})
    assert r_empty.json()["data"]["total"] == all_total


@pytest.mark.public
def test_api_pub_03_no_result_and_special_chars(anon_client):
    """API-PUB-03 / 05: 无结果搜索、特殊字符、超长字符串均不报 500"""
    for kw in [
        "__NON_EXISTENT_JOB_XYZ_99999__",
        "@#￥%……&*（）!~",
        "   ",
        "A" * 200,
    ]:
        r = anon_client.get("/jobs", params={"keyword": kw, "page": 1, "size": 10})
        assert r.status_code == 200, f"特殊关键词触发非 200: {kw} -> {r.status_code}"
        body = r.json()
        assert body["code"] == 200
        if kw == "__NON_EXISTENT_JOB_XYZ_99999__":
            assert body["data"]["total"] == 0
            assert body["data"]["records"] == []


@pytest.mark.public
def test_api_pub_06_single_and_multi_filters(anon_client):
    """API-PUB-06 / 07: 单条件与多条件组合筛选结果严格符合条件"""
    # 城市单筛
    r_city = anon_client.get("/jobs", params={"city": "广州", "page": 1, "size": 50})
    assert r_city.status_code == 200
    gz_jobs = r_city.json()["data"]["records"]
    assert len(gz_jobs) >= 5
    for item in gz_jobs:
        assert "广州" in (item["job"].get("city") or ""), f"城市筛选不符: {item['job']}"

    # 行业大类 + 求职类型 + 来源组合筛选
    r_combo = anon_client.get(
        "/jobs",
        params={
            "categoryGroup": "互联网与IT技术",
            "jobType": "CAMPUS",
            "sourcePlatform": "LOCAL",
            "page": 1,
            "size": 50,
        },
    )
    assert r_combo.status_code == 200
    combo_jobs = r_combo.json()["data"]["records"]
    assert len(combo_jobs) >= 1
    for item in combo_jobs:
        j = item["job"]
        assert j["categoryGroup"] == "互联网与IT技术"
        assert j["jobType"] == "CAMPUS"
        assert j["sourcePlatform"] == "LOCAL"


@pytest.mark.public
def test_api_pub_08_pagination_and_boundaries(anon_client):
    """API-PUB-08: 分页正常翻页且负数页码/超大 size 不报 500"""
    p1 = anon_client.get("/jobs", params={"page": 1, "size": 10}).json()["data"]
    p2 = anon_client.get("/jobs", params={"page": 2, "size": 10}).json()["data"]
    ids1 = {x["job"]["id"] for x in p1["records"]}
    ids2 = {x["job"]["id"] for x in p2["records"]}
    assert len(ids1) == 10 and len(ids2) >= 1
    assert ids1.isdisjoint(ids2), "第 1 页与第 2 页不应出现重复岗位"

    # 异常分页边界
    for params in [{"page": -1, "size": 10}, {"page": 0, "size": 10}, {"page": 1, "size": 9999}]:
        r = anon_client.get("/jobs", params=params)
        assert r.status_code in (200, 400), f"异常分页返回 {r.status_code}"
        assert r.status_code != 500


@pytest.mark.public
def test_api_pub_09_job_detail_and_category_tree(anon_client):
    """API-PUB-09 / 10 / 11: 岗位详情完整性、技能词典与 15 大行业分类树"""
    r_detail = anon_client.get("/jobs/1")
    assert r_detail.status_code == 200
    d = r_detail.json()["data"]
    assert d["job"]["title"]
    assert d["job"]["description"]
    assert d["job"]["requirements"]
    assert d["company"] and d["company"]["name"]
    all_skills = (d.get("requiredSkills") or []) + (d.get("preferredSkills") or [])
    assert len(all_skills) >= 2
    assert d["job"].get("embeddingJson") is None, "公开岗位详情不得泄露原始 embeddingJson"

    r_tree = anon_client.get("/categories/tree")
    assert r_tree.status_code == 200
    tree = r_tree.json()["data"]["tree"]
    assert len(tree) >= 15, f"应覆盖 15 大行业分类，当前 {len(tree)}"
    total_sub = sum(len(g.get("children", [])) for g in tree)
    assert total_sub >= 80, f"应覆盖 85 细分职能，当前 {total_sub}"

    r_skills = anon_client.get("/skills")
    assert r_skills.status_code == 200
    assert len(r_skills.json()["data"]) >= 200

    # 附录 B D2 严格断言：联网同步岗位不得显示“系统管理员”，且非硬件岗位不得误贴“CAN总线”
    r_online = anon_client.get("/jobs", params={"sourcePlatform": "ONLINE", "page": 1, "size": 50}).json()["data"]["records"]
    for item in r_online:
        assert item.get("hrName") != "系统管理员", f"联网岗位底部署名仍为系统管理员(D2): {item['job']['title']}"
        all_sk_names = [s.get("normalizedName") for s in (item.get("requiredSkills") or []) + (item.get("preferredSkills") or [])]
        if "硬件" not in (item["job"].get("categoryGroup") or "") and "制造" not in (item["job"].get("categoryGroup") or ""):
            assert "CAN总线" not in all_sk_names, f"非硬件岗位误贴 CAN总线(D2): {item['job']['title']} -> {all_sk_names}"
