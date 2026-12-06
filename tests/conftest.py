"""
智聘AI 自动化测试公共配置与夹具（Pytest）
支持通过命令行参数切换测试目标（默认本地开发服务，也可指向云端服务器）：
  python -m pytest tests --api-url http://106.55.186.159/api/v1 --web-url http://106.55.186.159
"""
from __future__ import annotations

import os
import pathlib
import re
import subprocess
import time
import uuid
from typing import Any, Dict, Optional

import pytest
import requests

PROJECT_ROOT = pathlib.Path(__file__).resolve().parent.parent
TEST_RESUMES_DIR = PROJECT_ROOT / "docs" / "test_resumes"


def pytest_addoption(parser: pytest.Parser) -> None:
    parser.addoption(
        "--api-url",
        action="store",
        default=os.environ.get("ZHIPIN_API_URL", "http://127.0.0.1:8080/api/v1"),
        help="Backend API base URL (default: http://127.0.0.1:8080/api/v1)",
    )
    parser.addoption(
        "--web-url",
        action="store",
        default=os.environ.get("ZHIPIN_WEB_URL", "http://127.0.0.1:5173"),
        help="Frontend web base URL (default: http://127.0.0.1:5173)",
    )


@pytest.fixture(scope="session")
def api_url(request: pytest.FixtureRequest) -> str:
    return str(request.config.getoption("--api-url")).rstrip("/")


@pytest.fixture(scope="session")
def web_url(request: pytest.FixtureRequest) -> str:
    return str(request.config.getoption("--web-url")).rstrip("/")


@pytest.fixture(scope="session")
def is_local_target(api_url: str) -> bool:
    return "127.0.0.1" in api_url or "localhost" in api_url


class ApiClient:
    def __init__(self, base_url: str, token: Optional[str] = None) -> None:
        self.base_url = base_url.rstrip("/")
        self.session = requests.Session()
        self.token = token

    def _headers(self, extra: Optional[Dict[str, str]] = None) -> Dict[str, str]:
        h: Dict[str, str] = {}
        if self.token:
            h["Authorization"] = f"Bearer {self.token}"
        if extra:
            h.update(extra)
        return h

    def request(self, method: str, path: str, **kwargs: Any) -> requests.Response:
        timeout = kwargs.pop("timeout", 45)
        extra_headers = kwargs.pop("headers", None)
        headers = self._headers(extra_headers)
        return self.session.request(method, self.base_url + path, headers=headers, timeout=timeout, **kwargs)

    def get(self, path: str, **kwargs: Any) -> requests.Response:
        return self.request("GET", path, **kwargs)

    def post(self, path: str, **kwargs: Any) -> requests.Response:
        return self.request("POST", path, **kwargs)

    def put(self, path: str, **kwargs: Any) -> requests.Response:
        return self.request("PUT", path, **kwargs)

    def patch(self, path: str, **kwargs: Any) -> requests.Response:
        return self.request("PATCH", path, **kwargs)

    def delete(self, path: str, **kwargs: Any) -> requests.Response:
        return self.request("DELETE", path, **kwargs)


def login_token(api_url: str, username: str, password: str = "123456") -> Dict[str, Any]:
    resp = requests.post(
        f"{api_url}/auth/login",
        json={"username": username, "password": password},
        timeout=20,
    )
    assert resp.status_code == 200, f"Login HTTP {resp.status_code} for {username}: {resp.text}"
    body = resp.json()
    assert body.get("code") == 200, f"Login API error for {username}: {body}"
    return body["data"]


@pytest.fixture(scope="session")
def anon_client(api_url: str) -> ApiClient:
    return ApiClient(api_url)


@pytest.fixture(scope="session")
def student1_session(api_url: str) -> Dict[str, Any]:
    return login_token(api_url, "student1")


@pytest.fixture(scope="session")
def student2_session(api_url: str) -> Dict[str, Any]:
    return login_token(api_url, "student2")


@pytest.fixture(scope="session")
def hr_session(api_url: str) -> Dict[str, Any]:
    return login_token(api_url, "hr_gz")


@pytest.fixture(scope="session")
def admin_session(api_url: str) -> Dict[str, Any]:
    return login_token(api_url, "admin")


@pytest.fixture(scope="session")
def student1_client(api_url: str, student1_session: Dict[str, Any]) -> ApiClient:
    return ApiClient(api_url, student1_session["token"])


@pytest.fixture(scope="session")
def student2_client(api_url: str, student2_session: Dict[str, Any]) -> ApiClient:
    return ApiClient(api_url, student2_session["token"])


@pytest.fixture(scope="session")
def hr_client(api_url: str, hr_session: Dict[str, Any]) -> ApiClient:
    return ApiClient(api_url, hr_session["token"])


@pytest.fixture(scope="session")
def admin_client(api_url: str, admin_session: Dict[str, Any]) -> ApiClient:
    return ApiClient(api_url, admin_session["token"])


def load_local_env() -> Dict[str, str]:
    env_path = PROJECT_ROOT / ".env"
    out: Dict[str, str] = {}
    if not env_path.exists():
        return out
    for line in env_path.read_text(encoding="utf-8").splitlines():
        m = re.match(r"^([^#=\s]+)=(.*)$", line.strip())
        if m:
            out[m.group(1).strip()] = m.group(2).strip()
    return out


def run_local_sql(sql: str) -> str:
    """Executes a SQL statement against the local MySQL instance (for DB assertions & test teardown)."""
    env = load_local_env()
    db_user_raw = env.get("DB_USERNAME", "")
    # Decode \uXXXX escapes if present in .env
    db_user = db_user_raw.encode("utf-8").decode("unicode_escape") if "\\u" in db_user_raw else db_user_raw
    db_pass = env.get("DB_PASSWORD", "")
    mysql_bin = r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
    if not pathlib.Path(mysql_bin).exists():
        mysql_bin = "mysql"
    proc = subprocess.run(
        [
            mysql_bin,
            "--default-character-set=utf8mb4",
            "-h", "127.0.0.1",
            "-P", "3306",
            "-u", db_user,
            f"-p{db_pass}",
            "resume_match_db",
            "-N",
            "-e", sql,
        ],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        timeout=20,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"MySQL query failed ({proc.returncode}): {proc.stderr}")
    return proc.stdout.strip()


@pytest.fixture(scope="module")
def ephemeral_student(api_url: str, is_local_target: bool):
    """Creates a clean temporary student account for upload/register tests and cleans it up in teardown."""
    uname = f"autotest_stu_{uuid.uuid4().hex[:8]}"
    resp = requests.post(
        f"{api_url}/auth/register",
        json={
            "username": uname,
            "password": "TestPassword123",
            "realName": "自动化测试学生",
            "role": "STUDENT",
            "email": f"{uname}@test.edu.cn",
        },
        timeout=20,
    )
    assert resp.status_code == 200 and resp.json().get("code") == 200, f"Failed creating temp student: {resp.text}"
    data = resp.json()["data"]
    uid = data["userId"]
    client = ApiClient(api_url, data["token"])
    yield {"userId": uid, "username": uname, "token": data["token"], "client": client}

    # Cleanup all artifacts created by this ephemeral user on local MySQL
    if is_local_target:
        try:
            run_local_sql(
                f"DELETE FROM resume_advice WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM match_result WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM job_application WHERE student_user_id={uid};"
                f"DELETE FROM user_job_behavior WHERE user_id={uid};"
                f"DELETE FROM resume_education WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM resume_experience WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM resume_project WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM resume_skill WHERE resume_id IN (SELECT id FROM resume WHERE user_id={uid});"
                f"DELETE FROM resume_parse_task WHERE user_id={uid};"
                f"DELETE FROM resume WHERE user_id={uid};"
                f"DELETE FROM sys_user WHERE id={uid};"
            )
        except Exception:
            pass


def wait_until(predicate, timeout_sec: float = 45.0, interval_sec: float = 1.0):
    deadline = time.time() + timeout_sec
    last_val = None
    while time.time() < deadline:
        last_val = predicate()
        if last_val:
            return last_val
        time.sleep(interval_sec)
    return last_val
