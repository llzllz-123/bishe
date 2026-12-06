"""
智聘AI 一键全量自动化测试执行器与报告生成器
用法：
  python tests/run_all_tests.py
  python tests/run_all_tests.py --api-url http://106.55.186.159/api/v1 --web-url http://106.55.186.159 --skip-unit
输出：
  - tests/junit-report.xml
  - tests/AUTOMATED_TEST_REPORT.md
"""
from __future__ import annotations

import argparse
import datetime
import pathlib
import platform
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
TESTS_DIR = ROOT / "tests"
BACKEND_DIR = ROOT / "backend"


def run_mvn_unit_tests() -> tuple[int, float, int, int, int, str]:
    t0 = time.perf_counter()
    cmd = [
        "mvn.cmd" if platform.system() == "Windows" else "mvn",
        "-s", str(BACKEND_DIR / "settings-aliyun.xml"),
        "-f", str(BACKEND_DIR / "pom.xml"),
        "test",
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    elapsed = time.perf_counter() - t0

    # Parse Surefire XML summaries
    surefire_dir = BACKEND_DIR / "target" / "surefire-reports"
    total = failures = errors = 0
    if surefire_dir.exists():
        for xml_file in surefire_dir.glob("TEST-*.xml"):
            try:
                root = ET.parse(xml_file).getroot()
                total += int(root.attrib.get("tests", 0))
                failures += int(root.attrib.get("failures", 0))
                errors += int(root.attrib.get("errors", 0))
            except Exception:
                pass
    return proc.returncode, elapsed, total, failures, errors, proc.stdout[-2500:]


def run_pytest_suite(api_url: str, web_url: str, marker: str | None) -> tuple[int, float, list[dict]]:
    junit_path = TESTS_DIR / "junit-report.xml"
    if junit_path.exists():
        junit_path.unlink()

    cmd = [
        sys.executable, "-m", "pytest",
        str(TESTS_DIR),
        "-v", "-s",
        f"--api-url={api_url}",
        f"--web-url={web_url}",
        f"--junitxml={junit_path}",
    ]
    if marker:
        cmd.extend(["-m", marker])

    t0 = time.perf_counter()
    proc = subprocess.run(cmd, cwd=str(ROOT))
    elapsed = time.perf_counter() - t0

    cases = []
    if junit_path.exists():
        tree = ET.parse(junit_path)
        for tc in tree.iter("testcase"):
            status = "PASS"
            detail = ""
            fail = tc.find("failure")
            err = tc.find("error")
            skip = tc.find("skipped")
            if fail is not None:
                status = "FAIL"
                detail = (fail.attrib.get("message") or "").splitlines()[0]
            elif err is not None:
                status = "ERROR"
                detail = (err.attrib.get("message") or "").splitlines()[0]
            elif skip is not None:
                status = "SKIP"
                detail = (skip.attrib.get("message") or "").splitlines()[0]
            cases.append({
                "suite": tc.attrib.get("classname", ""),
                "name": tc.attrib.get("name", ""),
                "time": float(tc.attrib.get("time", 0.0)),
                "status": status,
                "detail": detail,
            })
    return proc.returncode, elapsed, cases


def write_markdown_report(
    api_url: str,
    web_url: str,
    unit_info: tuple[bool, int, float, int, int, int],
    pytest_elapsed: float,
    cases: list[dict],
) -> pathlib.Path:
    now = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    u_ran, u_rc, u_elapsed, u_total, u_fail, u_err = unit_info

    p_total = len(cases)
    p_pass = sum(1 for c in cases if c["status"] == "PASS")
    p_fail = sum(1 for c in cases if c["status"] in ("FAIL", "ERROR"))
    p_skip = sum(1 for c in cases if c["status"] == "SKIP")

    lines = [
        "# 智聘AI 全链路自动化测试执行报告",
        "",
        f"> **执行时间**：{now}  ",
        f"> **测试目标 API**：`{api_url}`  ",
        f"> **测试目标 Web**：`{web_url}`  ",
        f"> **运行环境**：Python {platform.python_version()} · {platform.system()} {platform.release()}",
        "",
        "---",
        "",
        "## 一、总体执行摘要",
        "",
        "| 测试层 | 用例总数 | 通过 | 失败/错误 | 跳过 | 耗时(s) | 结论 |",
        "| :--- | :---: | :---: | :---: | :---: | :---: | :---: |",
    ]
    if u_ran:
        u_pass = max(0, u_total - u_fail - u_err)
        u_verdict = "✅ PASS" if u_rc == 0 else "❌ FAIL"
        lines.append(f"| Layer 1：JUnit 5 后端单元测试 (`mvn test`) | {u_total} | {u_pass} | {u_fail + u_err} | 0 | {u_elapsed:.2f} | {u_verdict} |")
    p_verdict = "✅ PASS" if p_fail == 0 else "❌ FAIL"
    lines.append(f"| Layer 2：Pytest 全栈 API / 安全 / AI / 性能 / Playwright UI | {p_total} | {p_pass} | {p_fail} | {p_skip} | {pytest_elapsed:.2f} | {p_verdict} |")

    lines.extend([
        "",
        "---",
        "",
        "## 二、自动化用例明细",
        "",
        "| 所属模块 | 测试用例 | 状态 | 耗时(s) | 备注 |",
        "| :--- | :--- | :---: | :---: | :--- |",
    ])
    for c in cases:
        badge = {"PASS": "✅ PASS", "FAIL": "❌ FAIL", "ERROR": "❌ ERROR", "SKIP": "⚠️ SKIP"}[c["status"]]
        note = c["detail"].replace("|", "\\|")[:120]
        lines.append(f"| `{c['suite']}` | `{c['name']}` | {badge} | {c['time']:.2f} | {note} |")

    report_path = TESTS_DIR / "AUTOMATED_TEST_REPORT.md"
    report_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return report_path


def main() -> int:
    parser = argparse.ArgumentParser(description="Run Zhipin AI automated test suite")
    parser.add_argument("--api-url", default="http://127.0.0.1:8080/api/v1")
    parser.add_argument("--web-url", default="http://127.0.0.1:5173")
    parser.add_argument("--skip-unit", action="store_true", help="Skip JUnit 5 mvn test")
    parser.add_argument("-m", "--marker", default=None, help="Pytest marker expression, e.g. 'not ui'")
    args = parser.parse_args()

    unit_info = (False, 0, 0.0, 0, 0, 0)
    if not args.skip_unit:
        print("=== [Layer 1/2] Running JUnit 5 Backend Unit Tests (mvn test) ===")
        rc, el, tot, fl, er, _ = run_mvn_unit_tests()
        unit_info = (True, rc, el, tot, fl, er)
        print(f"JUnit 5 finished: rc={rc}, tests={tot}, failures={fl}, errors={er}, elapsed={el:.2f}s\n")

    print("=== [Layer 2/2] Running Pytest Full-Stack API / AI / Security / Perf / UI Suite ===")
    p_rc, p_el, cases = run_pytest_suite(args.api_url, args.web_url, args.marker)
    report_path = write_markdown_report(args.api_url, args.web_url, unit_info, p_el, cases)
    print(f"\nAutomated test report generated -> {report_path}")
    return 0 if (unit_info[1] == 0 and p_rc == 0) else 1


if __name__ == "__main__":
    sys.exit(main())
