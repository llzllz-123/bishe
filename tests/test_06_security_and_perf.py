"""
第 9 节（SQL 注入、XSS 防御）+ 第 10 节（并发性能与响应耗时基线）自动化测试
"""
import concurrent.futures
import statistics
import time

import pytest
import requests


@pytest.mark.security
def test_sec_01_02_03_sql_injection_and_xss_payloads(anon_client, hr_client):
    """SEC-01 / 02 / 03: 岗位搜索与 HR 人才库检索抵御 SQL 注入与 XSS 载荷且不报 500"""
    all_total = anon_client.get("/jobs", params={"page": 1, "size": 10}).json()["data"]["total"]

    sqli_payloads = [
        "' OR '1'='1",
        "' OR 1=1 -- ",
        "1; DROP TABLE job; --",
        "' UNION SELECT username, password_hash FROM sys_user -- ",
        "%') OR 1=1#",
    ]
    for p in sqli_payloads:
        r = anon_client.get("/jobs", params={"keyword": p, "page": 1, "size": 20})
        assert r.status_code == 200, f"SQLi 载荷触发非 200: {p}"
        data = r.json()["data"]
        assert data["total"] < all_total, f"疑似 SQL 注入返回全表数据: payload={p}, total={data['total']}"

        r_hr = hr_client.get("/hr/candidates/search", params={"keyword": p})
        assert r_hr.status_code == 200, f"HR 检索 SQLi 触发非 200: {p}"
        assert r_hr.json()["code"] == 200

    xss_payloads = [
        "<script>alert(1)</script>",
        "<img src=x onerror=alert('xss')>",
        "javascript:alert(1)",
    ]
    for x in xss_payloads:
        r = anon_client.get("/jobs", params={"keyword": x, "page": 1, "size": 10})
        assert r.status_code == 200 and r.json()["code"] == 200


@pytest.mark.perf
def test_perf_01_02_concurrent_job_plaza_and_search(api_url):
    """PERF-01 / 02: 20 并发 × 5 轮（共 100 请求）压测岗位列表与搜索，错误率 0% 且平均耗时 < 1000ms"""
    def run_load(params):
        latencies = []
        errors = 0

        def worker(_):
            t0 = time.perf_counter()
            r = requests.get(f"{api_url}/jobs", params=params, timeout=15)
            ms = (time.perf_counter() - t0) * 1000.0
            ok = r.status_code == 200 and r.json().get("code") == 200
            return ok, ms

        with concurrent.futures.ThreadPoolExecutor(max_workers=20) as ex:
            for ok, ms in ex.map(worker, range(100)):
                if ok:
                    latencies.append(ms)
                else:
                    errors += 1
        latencies.sort()
        avg_ms = statistics.mean(latencies) if latencies else 99999.0
        p95_ms = latencies[min(len(latencies) - 1, int(len(latencies) * 0.95) - 1)] if latencies else 99999.0
        return errors, avg_ms, p95_ms

    err1, avg1, p95_1 = run_load({"page": 1, "size": 12})
    assert err1 == 0, f"岗位列表并发压测出现 {err1} 个错误"
    assert avg1 < 1000.0, f"岗位列表平均耗时超标: {avg1:.1f}ms (P95={p95_1:.1f}ms)"

    err2, avg2, p95_2 = run_load({"keyword": "Java", "page": 1, "size": 12})
    assert err2 == 0, f"岗位搜索并发压测出现 {err2} 个错误"
    assert avg2 < 1000.0, f"岗位搜索平均耗时超标: {avg2:.1f}ms (P95={p95_2:.1f}ms)"
    print(f"\n[PERF] /jobs list: avg={avg1:.1f}ms, p95={p95_1:.1f}ms | /jobs search: avg={avg2:.1f}ms, p95={p95_2:.1f}ms")


@pytest.mark.perf
def test_perf_03_recommendation_warm_latency(student1_client):
    """PERF-03: 推荐接口二次命中 Redis 缓存耗时 < 250ms"""
    # Warm up
    student1_client.get("/match/recommendations", params={"resumeId": 1, "topN": 12})
    latencies = []
    for _ in range(5):
        t0 = time.perf_counter()
        r = student1_client.get("/match/recommendations", params={"resumeId": 1, "topN": 12})
        ms = (time.perf_counter() - t0) * 1000.0
        assert r.status_code == 200 and r.json()["data"]["cacheHit"] is True
        latencies.append(ms)
    avg_ms = statistics.mean(latencies)
    assert avg_ms < 250.0, f"推荐缓存命中耗时偏高: {avg_ms:.1f}ms"
    print(f"\n[PERF] /match/recommendations (Redis hit): avg={avg_ms:.1f}ms")
