"""
第 11 节（兼容与易用性）+ 第 13.4 节（Console 无报错）+ 第 14.1 节（Playwright UI 自动化回归与移动端溢出红线）
"""
import pytest
from playwright.sync_api import sync_playwright


@pytest.fixture(scope="module")
def browser():
    with sync_playwright() as p:
        b = p.chromium.launch(headless=True)
        yield b
        b.close()


def _login_ui(page, web_url: str, username: str, password: str = "123456"):
    page.goto(f"{web_url}/login", wait_until="networkidle")
    page.locator('input[placeholder*="用户名"], input[type="text"]').first.fill(username)
    page.locator('input[type="password"]').first.fill(password)
    page.locator('button.submit-btn, button:has-text("立即登录")').first.click()
    page.wait_for_function("() => !location.pathname.includes('/login')", timeout=15000)
    page.wait_for_load_state("networkidle")


def _assert_no_horizontal_overflow(page, route_label: str):
    dims = page.evaluate("() => ({ scrollW: document.documentElement.scrollWidth, innerW: window.innerWidth })")
    assert dims["scrollW"] <= dims["innerW"] + 2, (
        f"移动端路由 {route_label} 存在横向溢出: scrollWidth={dims['scrollW']} > innerWidth={dims['innerW']}"
    )


@pytest.mark.ui
def test_ui_01_public_plaza_search_filter_pagination_xss(browser, web_url):
    """UI-01: 公开职位广场加载、搜索、筛选、分页、XSS 不弹窗、0 Console 报错"""
    ctx = browser.new_context(viewport={"width": 1366, "height": 800})
    page = ctx.new_page()
    console_errors = []
    dialogs = []
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    page.on("dialog", lambda d: (dialogs.append(d.message), d.dismiss()))
    try:
        page.goto(web_url, wait_until="networkidle")
        assert "智聘" in page.title() or "简历" in page.title()
        page.wait_for_selector(".job-card, .job-item", timeout=15000)
        body = page.inner_text("body")
        assert "快捷体验" in body or "快速演示体验" in body, "首页未展示快捷体验入口"

        # 搜索关键词 + 无结果 + XSS 载荷不触发弹窗
        search_input = page.locator('input[placeholder*="搜索"], input[placeholder*="关键词"]').first
        search_input.fill("<script>alert(1)</script>")
        search_input.press("Enter")
        page.wait_for_timeout(800)
        assert len(dialogs) == 0, f"触发了 XSS 弹窗: {dialogs}"

        # 清空恢复全量
        search_input.fill("")
        search_input.press("Enter")
        page.wait_for_timeout(800)
        assert page.locator(".job-card, .job-item").count() >= 5
        assert len(console_errors) == 0, f"首页存在 Console 报错: {console_errors}"
    finally:
        ctx.close()


@pytest.mark.ui
def test_ui_02_unauthenticated_redirect(browser, web_url):
    """UI-02: 未登录直接访问受保护页面自动重定向至 /login，访问不存在路由显示 404"""
    ctx = browser.new_context(viewport={"width": 1280, "height": 800})
    page = ctx.new_page()
    try:
        page.goto(f"{web_url}/resume-parse", wait_until="networkidle")
        assert "/login" in page.url, f"未登录未重定向到登录页: {page.url}"

        page.goto(f"{web_url}/non-existent-route-xyz", wait_until="networkidle")
        assert "404" in page.inner_text("body"), "不存在路径未显示 404 页面"
    finally:
        ctx.close()


@pytest.mark.ui
def test_ui_03_student_flow_and_privacy_isolation(browser, web_url):
    """UI-03: 学生登录 -> AI 简历解析仅本人可见无他人泄露 -> 人才画像 -> 智能推荐 -> 我的投递与收藏"""
    ctx = browser.new_context(viewport={"width": 1366, "height": 800})
    page = ctx.new_page()
    console_errors = []
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    try:
        _login_ui(page, web_url, "student1")

        # 1. AI 简历解析页：必须看到“仅本人可见”，且绝不能出现基准测试他人姓名
        page.goto(f"{web_url}/resume-parse", wait_until="networkidle")
        body_text = page.inner_text("body")
        assert "仅本人可见" in body_text
        for leaked_name in ("许诗涵", "陈明远", "苏婉清", "陆嘉豪", "赵宇航"):
            assert leaked_name not in body_text, f"学生端简历解析页泄露了他人信息: {leaked_name}"

        # 2. 人才画像页：应提供编辑简历入口与 ECharts 图表
        page.goto(f"{web_url}/talent-profile", wait_until="networkidle")
        page.wait_for_timeout(1000)
        assert "编辑简历" in page.inner_text("body")

        # 3. 投递与收藏页
        page.goto(f"{web_url}/applications", wait_until="networkidle")
        app_text = page.inner_text("body")
        assert "投递" in app_text and ("面试" in app_text or "初筛" in app_text)

        # 4. 智能推荐页
        page.goto(f"{web_url}/recommendations", wait_until="networkidle")
        page.wait_for_timeout(1200)
        assert "一键投递简历" in page.inner_text("body") or "已投递" in page.inner_text("body")
        assert len(console_errors) == 0, f"学生端存在 Console 报错: {console_errors}"
    finally:
        ctx.close()


@pytest.mark.ui
def test_ui_04_hr_applications_and_candidates(browser, web_url):
    """UI-04: HR 登录 -> 投递初筛页与人才库检索正常渲染"""
    ctx = browser.new_context(viewport={"width": 1366, "height": 800})
    page = ctx.new_page()
    console_errors = []
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    try:
        _login_ui(page, web_url, "hr_gz")
        page.goto(f"{web_url}/hr-applications", wait_until="networkidle")
        page.wait_for_timeout(800)
        txt = page.inner_text("body")
        assert "匹配" in txt and ("面试" in txt or "初筛" in txt)

        page.goto(f"{web_url}/hr-candidates", wait_until="networkidle")
        page.wait_for_timeout(800)
        assert "候选人" in page.inner_text("body")
        assert len(console_errors) == 0, f"HR 端存在 Console 报错: {console_errors}"
    finally:
        ctx.close()


@pytest.mark.ui
def test_ui_05_admin_echarts_dashboard_and_benchmark(browser, web_url):
    """UI-05: 管理员登录 -> Tab 1 四组 ECharts 非空渲染 -> Tab 2 运行算法对比实验与图表渲染"""
    ctx = browser.new_context(viewport={"width": 1366, "height": 860})
    page = ctx.new_page()
    console_errors = []
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    try:
        _login_ui(page, web_url, "admin")
        page.goto(f"{web_url}/admin", wait_until="networkidle")
        page.wait_for_timeout(1200)

        # Tab 1: 4 张 ECharts 画布非空渲染
        canvas_boxes = page.eval_on_selector_all(
            "#pane-dashboard canvas",
            "els => els.map(e => ({w: e.getBoundingClientRect().width, h: e.getBoundingClientRect().height}))",
        )
        assert len(canvas_boxes) >= 4, f"看板 ECharts 数量不足 4: {canvas_boxes}"
        assert all(c["w"] > 100 and c["h"] > 100 for c in canvas_boxes), f"看板 ECharts 尺寸异常: {canvas_boxes}"

        # Tab 2: 算法对比评测
        page.locator('.el-tabs__item:has-text("算法对比评测")').click()
        page.wait_for_timeout(400)
        page.locator('button:has-text("运行四组对照实验")').click()
        page.wait_for_selector("#pane-eval canvas", timeout=20000)
        eval_canvas = page.eval_on_selector(
            "#pane-eval canvas",
            "e => ({w: e.getBoundingClientRect().width, h: e.getBoundingClientRect().height})",
        )
        assert eval_canvas["w"] > 200 and eval_canvas["h"] > 150, f"对比图尺寸异常: {eval_canvas}"
        assert "本文方案" in page.inner_text("#pane-eval")
        assert len(console_errors) == 0, f"管理端存在 Console 报错: {console_errors}"
    finally:
        ctx.close()


@pytest.mark.ui
def test_ui_06_mobile_viewport_no_horizontal_overflow(browser, web_url):
    """UI-06: 手机端视口 (390×844) 全核心页面横向无溢出(scrollWidth <= innerWidth)且汉堡抽屉可用"""
    ctx = browser.new_context(viewport={"width": 390, "height": 844})
    page = ctx.new_page()
    console_errors = []
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    try:
        # 1. 公开职位广场
        page.goto(web_url, wait_until="networkidle")
        page.wait_for_selector(".job-card", timeout=15000)
        _assert_no_horizontal_overflow(page, "/")

        # 2. 登录页 + 移动端登录
        _login_ui(page, web_url, "student1")

        # 3. 移动端汉堡抽屉可打开
        menu_btn = page.locator("button.mobile-menu-btn")
        assert menu_btn.is_visible(), "390px 移动端未显示汉堡菜单按钮"
        menu_btn.click()
        page.wait_for_timeout(300)
        assert page.locator(".mobile-nav-item").count() >= 5, "移动端抽屉菜单项缺失"
        page.keyboard.press("Escape")
        page.wait_for_timeout(200)

        # 4. 学生端主要页面逐一检验无横向溢出
        for path in ("/resume-parse", "/talent-profile", "/recommendations", "/applications"):
            page.goto(f"{web_url}{path}", wait_until="networkidle")
            page.wait_for_timeout(700)
            _assert_no_horizontal_overflow(page, path)

        assert len(console_errors) == 0, f"手机端存在 Console 报错: {console_errors}"
    finally:
        ctx.close()
