# 智聘AI 全链路自动化测试执行报告

> **执行时间**：2026-12-06 19:32:47  
> **测试目标 API**：`http://127.0.0.1:8080/api/v1`  
> **测试目标 Web**：`http://127.0.0.1:5173`  
> **运行环境**：Python 3.11.9 · Windows 10

---

## 一、总体执行摘要

| 测试层 | 用例总数 | 通过 | 失败/错误 | 跳过 | 耗时(s) | 结论 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Layer 1：JUnit 5 后端单元测试 (`mvn test`) | 12 | 12 | 0 | 0 | 10.66 | ✅ PASS |
| Layer 2：Pytest 全栈 API / 安全 / AI / 性能 / Playwright UI | 35 | 35 | 0 | 0 | 38.75 | ✅ PASS |

---

## 二、自动化用例明细

| 所属模块 | 测试用例 | 状态 | 耗时(s) | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| `tests.test_01_public_jobs` | `test_api_pub_01_health_and_homepage_jobs` | ✅ PASS | 0.20 |  |
| `tests.test_01_public_jobs` | `test_api_pub_02_keyword_search_and_empty_restore` | ✅ PASS | 0.12 |  |
| `tests.test_01_public_jobs` | `test_api_pub_03_no_result_and_special_chars` | ✅ PASS | 0.07 |  |
| `tests.test_01_public_jobs` | `test_api_pub_06_single_and_multi_filters` | ✅ PASS | 0.05 |  |
| `tests.test_01_public_jobs` | `test_api_pub_08_pagination_and_boundaries` | ✅ PASS | 0.10 |  |
| `tests.test_01_public_jobs` | `test_api_pub_09_job_detail_and_category_tree` | ✅ PASS | 0.09 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_01_02_03_register_duplicate_and_validation` | ✅ PASS | 0.41 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_04_05_login_and_no_user_enumeration` | ✅ PASS | 0.11 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_06_unauthenticated_and_forged_token` | ✅ PASS | 0.07 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_07_10_rbac_and_strict_student_privacy_isolation` | ✅ PASS | 0.59 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_08_multi_session_concurrent_requests` | ✅ PASS | 0.03 |  |
| `tests.test_02_auth_rbac_isolation` | `test_api_auth_09_disabled_account_blocked` | ✅ PASS | 0.21 |  |
| `tests.test_02_auth_rbac_isolation` | `test_sec_04_06_password_bcrypt_and_no_sensitive_leak` | ✅ PASS | 0.07 |  |
| `tests.test_02_auth_rbac_isolation` | `test_sec_05_login_brute_force_rate_limit` | ✅ PASS | 0.13 |  |
| `tests.test_03_resume_parse_and_files` | `test_api_parse_05_06_07_reject_spoofed_corrupt_and_unsupported_files` | ✅ PASS | 0.17 |  |
| `tests.test_03_resume_parse_and_files` | `test_api_parse_01_04_08_09_end_to_end_parse_desensitize_and_delete` | ✅ PASS | 3.87 |  |
| `tests.test_03_resume_parse_and_files` | `test_api_parse_02_03_docx_and_blank_pdf_handling` | ✅ PASS | 4.24 |  |
| `tests.test_04_match_advice_and_ai` | `test_api_match_01_02_03_04_profile_six_dim_formula_and_cache` | ✅ PASS | 0.30 |  |
| `tests.test_04_match_advice_and_ai` | `test_api_match_05_08_10_cross_industry_and_only_qualified` | ✅ PASS | 0.41 |  |
| `tests.test_04_match_advice_and_ai` | `test_api_match_06_07_09_explain_star_advice_and_empty_resume` | ✅ PASS | 0.19 |  |
| `tests.test_04_match_advice_and_ai` | `test_api_ai_01_graceful_degradation_toggle` | ✅ PASS | 0.17 |  |
| `tests.test_04_match_advice_and_ai` | `test_api_ai_02_prompt_injection_resilience` | ✅ PASS | 0.19 |  |
| `tests.test_05_hr_applications_admin` | `test_api_hr_01_02_03_05_candidates_ranking_privacy_and_jd_parse` | ✅ PASS | 0.94 |  |
| `tests.test_05_hr_applications_admin` | `test_api_hr_04_job_publish_review_and_offline_sync` | ✅ PASS | 0.22 |  |
| `tests.test_05_hr_applications_admin` | `test_api_app_01_02_03_full_application_interview_closed_loop` | ✅ PASS | 0.26 |  |
| `tests.test_05_hr_applications_admin` | `test_api_adm_01_02_03_analytics_benchmark_and_sync` | ✅ PASS | 0.45 |  |
| `tests.test_06_security_and_perf` | `test_sec_01_02_03_sql_injection_and_xss_payloads` | ✅ PASS | 0.43 |  |
| `tests.test_06_security_and_perf` | `test_perf_01_02_concurrent_job_plaza_and_search` | ✅ PASS | 0.64 |  |
| `tests.test_06_security_and_perf` | `test_perf_03_recommendation_warm_latency` | ✅ PASS | 0.23 |  |
| `tests.test_07_ui_playwright` | `test_ui_01_public_plaza_search_filter_pagination_xss` | ✅ PASS | 4.11 |  |
| `tests.test_07_ui_playwright` | `test_ui_02_unauthenticated_redirect` | ✅ PASS | 0.86 |  |
| `tests.test_07_ui_playwright` | `test_ui_03_student_flow_and_privacy_isolation` | ✅ PASS | 4.83 |  |
| `tests.test_07_ui_playwright` | `test_ui_04_hr_applications_and_candidates` | ✅ PASS | 4.85 |  |
| `tests.test_07_ui_playwright` | `test_ui_05_admin_echarts_dashboard_and_benchmark` | ✅ PASS | 5.57 |  |
| `tests.test_07_ui_playwright` | `test_ui_06_mobile_viewport_smoke` | ✅ PASS | 1.17 |  |
