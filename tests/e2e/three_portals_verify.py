"""
Three-portal desktop + responsive + real-API browser verification for T05.
Runs against this worktree's isolated Harness instance after `./harness/run up && ./harness/run seed`.
Never writes plaintext service codes, passwords, or full personal phone/address into logs or screenshots.
"""
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from pathlib import Path
import json
import os
import re
import sys
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]
STATE = json.loads((ROOT / "harness/.runtime/state.json").read_text())
FRONTEND_URL = f"http://127.0.0.1:{STATE['frontend']['port']}"
OUT_DIR = ROOT / "harness/evidence/three-portals"
OUT_DIR.mkdir(parents=True, exist_ok=True)
PASSWORD = os.environ.get("HC_ACCEPTANCE_PASSWORD", "HomeCare@2026")

TZ = ZoneInfo("Asia/Shanghai")
NOW = datetime.now(TZ)
TODAY = NOW.strftime("%Y-%m-%d")

# Pick a 2-hour window starting near NOW so `issueCode` is immediately valid (within 15 min before start .. end)
# Clamp safely within [00:15, 21:50] so start < end on the same calendar day
start_dt = NOW
if start_dt.hour >= 21:
    start_dt = start_dt.replace(hour=20, minute=0, second=0, microsecond=0)
elif start_dt.hour == 0 and start_dt.minute < 15:
    start_dt = start_dt.replace(hour=0, minute=15, second=0, microsecond=0)
end_dt = start_dt + timedelta(hours=2)
WIN_START = start_dt.strftime("%H:%M")
WIN_END = end_dt.strftime("%H:%M")
AV_START = f"{max(0, start_dt.hour - 1):02d}:00"
AV_END = f"{min(23, end_dt.hour + 1):02d}:59"

traffic = []
page_errors = []
checks = []


def record(name: str, passed: bool, detail: str = ""):
    checks.append({"check": name, "passed": passed, "detail": detail})
    tag = "PASS" if passed else "FAIL"
    print(f"[{tag}] {name}: {detail}", flush=True)
    if not passed:
        raise AssertionError(f"{name} failed: {detail}")


def safe_snap(page, filename: str, full_page: bool = False):
    page.wait_for_timeout(550)
    # Guard against leaking plaintext 6-digit service codes into screenshots
    assert page.locator(".service-code-digits").count() == 0, "Refusing screenshot while service code is visible!"
    page.screenshot(path=str(OUT_DIR / filename), full_page=full_page)


def open_demo_panel(page):
    trigger = page.locator(".demo-dock-trigger")
    if trigger.get_attribute("aria-expanded") != "true":
        trigger.click()
        page.wait_for_timeout(250)


def switch_role(page, role_label: str):
    open_demo_panel(page)
    page.locator("#demo-control-panel").get_by_role("button", name=role_label, exact=True).click()
    page.wait_for_timeout(1100)


def dismiss_alert_if_open(page):
    dialog = page.locator("dialog.app-dialog[open]")
    if dialog.count() > 0:
        ok_btn = dialog.get_by_role("button", name="我知道了")
        if ok_btn.count() > 0:
            ok_btn.first.click()
            page.wait_for_timeout(350)


def assert_no_sensitive_on_home(page, label: str):
    text = page.locator("main").inner_text()
    has_phone = bool(re.search(r"1[3-9]\d-\d{4}-\d{4}", text))
    has_addr = "翠微南里" in text or "知春里" in text
    has_code = page.locator(".service-code-digits").count() > 0
    record(
        f"privacy:{label}",
        (not has_phone) and (not has_addr) and (not has_code),
        f"phone={has_phone}, addr={has_addr}, plaintext_code={has_code}",
    )


def assert_no_horizontal_overflow(page, label: str):
    metrics = page.evaluate(
        "() => ({ scrollW: document.documentElement.scrollWidth, clientW: document.documentElement.clientWidth })"
    )
    ok = metrics["scrollW"] <= metrics["clientW"] + 2
    record(
        f"overflow:{label}",
        ok,
        f"scrollWidth={metrics['scrollW']} clientWidth={metrics['clientW']}",
    )


with sync_playwright() as pw:
    browser = pw.chromium.launch()
    page = browser.new_page(viewport={"width": 1440, "height": 960}, timezone_id="Asia/Shanghai")
    page.set_default_timeout(8000)

    page.on(
        "response",
        lambda r: traffic.append([r.request.method, r.url.split("/api/")[1].split("?")[0], r.status])
        if "/api/" in r.url
        else None,
    )
    page.on("pageerror", lambda e: page_errors.append(str(e)))

    try:
        # 1. Open app & verify live backend connection + clean Elder Home
        page.goto(FRONTEND_URL, wait_until="networkidle")
        page.wait_for_timeout(1000)

        dock_text = page.locator(".demo-dock-trigger").inner_text()
        record("live-api-connected", "实时联调" in dock_text, f"dock={dock_text}")
        record("no-mobile-frame", page.locator(".mobile-device").count() == 0, "simulated phone frame removed")
        assert_no_sensitive_on_home(page, "elder-initial")
        safe_snap(page, "01-elder-initial-1440.png")

        # 2. U2: Switch to Worker U-WORKER-01 and publish availability for TODAY via UI
        switch_role(page, "劳务端")
        assert_no_sensitive_on_home(page, "worker-initial")
        page.get_by_role("button", name="工作日历").first.click()
        page.wait_for_timeout(700)
        page.fill("#av-date", TODAY)
        page.fill("#av-start", AV_START)
        page.fill("#av-end", AV_END)
        page.get_by_role("button", name="发布可用时段").click()
        page.wait_for_timeout(900)
        dismiss_alert_if_open(page)
        record(
            "U2:publish-availability",
            any(m == "POST" and p == "m2/availability" and s in (200, 201) for m, p, s in traffic),
            f"published {TODAY} {AV_START}-{AV_END}",
        )

        # 3. U1: Switch back to Elder U-ELDER-01 and book a real visit for TODAY via Home quick booking
        switch_role(page, "老人端")
        page.locator(".elder-svc-tile").first.click()
        page.wait_for_timeout(400)
        page.get_by_role("button", name="下一步：选择上门时间").click()
        page.wait_for_timeout(300)
        page.fill("#book-date", TODAY)
        page.fill("#book-start", WIN_START)
        page.fill("#book-end", WIN_END)
        page.get_by_role("button", name="下一步：核对费用与匹配").click()
        page.wait_for_timeout(900)
        page.get_by_role("button", name="确认提交预约").click()
        page.wait_for_timeout(1200)
        dismiss_alert_if_open(page)

        record(
            "U1:real-m2-reservation",
            any(m == "POST" and p == "m2/reservations" and s in (200, 201) for m, p, s in traffic),
            f"booked {TODAY} {WIN_START}-{WIN_END}",
        )

        # Verify Elder Home now shows imminent visit with "出示服务码" primary button!
        page.wait_for_timeout(800)
        has_show_code_btn = page.get_by_role("button", name="出示服务码").count() > 0
        record("elder-imminent-cta", has_show_code_btn, "Hero shows 出示服务码 for today's live visit")
        assert_no_sensitive_on_home(page, "elder-imminent")
        safe_snap(page, "01-elder-home-1440.png")

        # Test Elder Large-Text Mode (大字模式)
        page.get_by_role("button", name="大字模式").click()
        page.wait_for_timeout(400)
        assert_no_horizontal_overflow(page, "elder-1440-large")
        safe_snap(page, "01-elder-home-large-1440.png")
        page.get_by_role("button", name="大字模式").click()
        page.wait_for_timeout(300)

        # Issue real 6-digit service code via modal (do NOT log or screenshot the code!)
        page.get_by_role("button", name="出示服务码").click()
        page.wait_for_timeout(900)
        service_code = page.locator(".service-code-digits").inner_text().strip()
        record("elder-issue-code", bool(re.fullmatch(r"\d{6}", service_code)), "6-digit code issued via M3 API")
        page.keyboard.press("Escape")
        page.wait_for_timeout(350)

        # 4. Worker Portal: verify SAME visit appears in 当前任务 & 今日时间轴
        switch_role(page, "劳务端")
        page.wait_for_timeout(700)
        assert_no_sensitive_on_home(page, "worker-live")
        worker_text = page.locator("main").inner_text()
        record(
            "worker-sees-same-visit",
            WIN_START in worker_text and "输入服务码" in worker_text and "无法核码?" in worker_text,
            f"window {WIN_START}-{WIN_END} visible on worker desk",
        )
        safe_snap(page, "02-worker-home-1440.png")

        # Verify "无法核码?" opens exception report modal and does NOT allow direct check-in
        page.get_by_role("button", name="无法核码?").click()
        page.wait_for_timeout(400)
        exc_modal_text = page.locator("dialog.app-dialog[open]").inner_text()
        record(
            "worker-no-code-bypass",
            "不允许直接签到" in exc_modal_text and "提交异常登记" in exc_modal_text,
            "Exception modal enforces manual verification without direct check-in",
        )
        page.keyboard.press("Escape")
        page.wait_for_timeout(300)

        # Worker checks in with real 6-digit code
        page.get_by_role("button", name="输入服务码").click()
        page.wait_for_timeout(350)
        page.fill("#m3-checkin-code", service_code)
        page.get_by_role("button", name="确认签到").click()
        page.wait_for_timeout(900)
        dismiss_alert_if_open(page)
        record(
            "worker-real-checkin",
            any(m == "POST" and p.endswith("/check-in") and s == 200 for m, p, s in traffic),
            "Worker checked in with real 6-digit service code",
        )

        # 5. Admin Portal: verify SAME visit is live on Admin Overview + KPI == Donut center
        switch_role(page, "管理端")
        page.wait_for_timeout(900)
        kpi_val = page.locator(".admin-kpi-num").first.inner_text().strip()
        donut_val = page.locator(".admin-donut-total").inner_text().strip()
        admin_text = page.locator("main").inner_text()
        record(
            "admin-kpi-matches-donut",
            kpi_val == donut_val and int(kpi_val) >= 1,
            f"KPI={kpi_val}, Donut={donut_val}",
        )
        record(
            "admin-no-proxy-checkin",
            "输入服务码" not in admin_text and "确认服务完成" not in admin_text,
            "Admin overview does not allow acting as elder/worker check-in/confirm",
        )
        safe_snap(page, "03-admin-home-1440.png")

        # Switch date filter to "全部日期" to also verify full dataset donut & pending table
        page.locator('select[aria-label="统计日期筛选"]').select_option("ALL")
        page.wait_for_timeout(500)
        kpi_all = page.locator(".admin-kpi-num").first.inner_text().strip()
        donut_all = page.locator(".admin-donut-total").inner_text().strip()
        record(
            "admin-all-dates-consistent",
            kpi_all == donut_all and int(kpi_all) >= 5,
            f"ALL dates KPI={kpi_all}, Donut={donut_all}",
        )
        safe_snap(page, "03-admin-home-all-1440.png")

        # 6. U5: Admin Reload stays on Admin Console (fixes round1 reload.png bug!)
        page.reload(wait_until="networkidle")
        page.wait_for_timeout(1000)
        record(
            "U5:admin-reload-stays-admin",
            "工作概览" in page.locator("main").inner_text(),
            "Admin remains on Admin Console after full page reload",
        )

        # 7. U5 + Empty/NO_CANDIDATE state: Switch to Elder U-ELDER-02 (no active visits, has R2 NO_CANDIDATE)
        switch_role(page, "老人端")
        open_demo_panel(page)
        page.select_option("#demo-account-select", "U-ELDER-02")
        page.wait_for_timeout(1100)
        elder2_text = page.locator("main").inner_text()
        record(
            "U5:elder-switch-isolation-and-nocandidate",
            "陈淑芬" in elder2_text and "张建国" not in elder2_text and "暂时没有合适的人" in elder2_text,
            "U-ELDER-02 isolated from U-ELDER-01 and sees NO_CANDIDATE state honestly",
        )
        safe_snap(page, "04-elder-nocandidate-1440.png")

        # 8. API Error Handling Check (intercept /api/m3/orders -> 500)
        page.route("**/api/m3/orders**", lambda route: route.fulfill(status=500, content_type="application/json", body='{"code":10500,"message":"模拟接口异常","data":null}'))
        page.reload(wait_until="networkidle")
        page.wait_for_timeout(900)
        err_text = page.locator("main").inner_text()
        record(
            "error-state-honest",
            "部分实时数据未能加载" in err_text and "重试加载" in err_text,
            "Shows honest error notice and retry button on 500",
        )
        page.unroute("**/api/m3/orders**")

        # 9. Keyboard focus check on Elder Home
        switch_role(page, "老人端")
        page.wait_for_timeout(600)
        page.keyboard.press("Tab")
        page.keyboard.press("Tab")
        focused_tag = page.evaluate("() => document.activeElement?.tagName")
        record("keyboard-focus", focused_tag in ("A", "BUTTON"), f"activeElement={focused_tag}")

        # 10. Responsive Breakpoint Sweep: 320, 368, 390, 768, 900, 1024, 1440
        widths = [320, 368, 390, 768, 900, 1024, 1440]
        for role_name, role_slug in [("老人端", "elder"), ("劳务端", "worker"), ("管理端", "admin")]:
            switch_role(page, role_name)
            for w in widths:
                h = 844 if w < 500 else 900 if w < 1200 else 960
                page.set_viewport_size({"width": w, "height": h})
                page.wait_for_timeout(300)
                assert_no_horizontal_overflow(page, f"{role_slug}-{w}px")
                if w in (390, 900):
                    safe_snap(page, f"responsive-{role_slug}-{w}px.png")

        record("zero-page-errors", len(page_errors) == 0, f"page_errors={page_errors}")
    finally:
        (OUT_DIR / "verify-summary.json").write_text(
            json.dumps(
                {
                    "date": TODAY,
                    "window": f"{WIN_START}-{WIN_END}",
                    "checks": checks,
                    "pageErrors": page_errors,
                    "apiCallsCount": len(traffic),
                    "apiSummary": sorted(list({f"{m} {p} -> {s}" for m, p, s in traffic})),
                },
                ensure_ascii=False,
                indent=2,
            )
        )
        browser.close()

print(f"\nALL {len(checks)} CHECKS PASSED! Evidence saved to {OUT_DIR}", flush=True)
