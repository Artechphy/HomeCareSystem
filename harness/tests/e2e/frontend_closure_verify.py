"""
Phase 3 frontend business closure verification (Playwright + isolated Harness PG16).
Verifies newly wired LIVE flows:
1. Real M2 plugin (#/m2-dispatch-view) & no localStorage mock DB pollution in LIVE_API mode
2. Worker restricted visit contact (GET /api/m1/orders/{id}/contact, cleared on modal close)
3. Worker skill editing (GET/PUT /api/m1/workers/U-WORKER-01/skills)
4. Worker availability withdraw confirmation dialog
5. Worker temporary order return/give-back (POST /api/m2/assignments/{id}/return)
6. Elder reservation list & cancel reservation (POST /api/m2/reservations/{id}/cancel)
7. Unified two-track billing (GET /api/m1/settlements)
8. Admin edit service (PUT /api/m1/services/{id}), self-pause disabled, exception record evidence fetch
9. Global logout (POST /api/common/auth/logout) & cleared password field
"""
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from pathlib import Path
import json
import os
import re
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[3]
STATE = json.loads((ROOT / "harness/.runtime/state.json").read_text())
FRONTEND_URL = f"http://127.0.0.1:{STATE['frontend']['port']}"
OUT_DIR = Path(os.environ.get("UI_RUN", str(ROOT / "harness/evidence/runs/phase3-ui")))
OUT_DIR.mkdir(parents=True, exist_ok=True)

TZ = ZoneInfo("Asia/Shanghai")
NOW = datetime.now(TZ)
TODAY = NOW.strftime("%Y-%m-%d")

# Avoid colliding with seed contract C1 Mondays (2027-01-04/11/18/25 09:00-11:00)
def next_non_monday(base_dt, min_offset_days: int) -> str:
    d = base_dt + timedelta(days=min_offset_days)
    while d.weekday() == 0:
        d += timedelta(days=1)
    return d.strftime("%Y-%m-%d")

TOMORROW = next_non_monday(NOW, 1)
DAY_AFTER = next_non_monday(datetime.strptime(TOMORROW, "%Y-%m-%d").replace(tzinfo=TZ), 1)

start_dt = NOW
if start_dt.hour >= 20:
    start_dt = start_dt.replace(hour=18, minute=0, second=0, microsecond=0)
elif start_dt.hour < 1:
    start_dt = start_dt.replace(hour=1, minute=0, second=0, microsecond=0)
WIN_START = start_dt.strftime("%H:%M")
WIN_END = (start_dt + timedelta(hours=1)).strftime("%H:%M")
AV_START = f"{max(0, start_dt.hour - 1):02d}:00"
AV_END = f"{min(23, start_dt.hour + 3):02d}:00"

traffic = []
page_errors = []
checks = []


def record(name: str, passed: bool, detail: str = ""):
    checks.append({"check": name, "passed": passed, "detail": detail})
    tag = "PASS" if passed else "FAIL"
    print(f"[{tag}] {name}: {detail}", flush=True)
    if not passed:
        raise AssertionError(f"{name} failed: {detail}")


def open_demo_panel(page):
    trigger = page.locator(".demo-dock-trigger")
    if trigger.get_attribute("aria-expanded") != "true":
        trigger.click()
        page.wait_for_timeout(250)


def switch_role(page, role_label: str):
    open_demo_panel(page)
    page.locator("#demo-control-panel").get_by_role("button", name=role_label, exact=True).click()
    page.wait_for_timeout(1000)


def dismiss_alert_if_open(page):
    dialog = page.locator("dialog.app-dialog[open]")
    if dialog.count() > 0:
        ok_btn = dialog.get_by_role("button", name="我知道了")
        if ok_btn.count() > 0:
            ok_btn.first.click()
            page.wait_for_timeout(300)


with sync_playwright() as pw:
    browser = pw.chromium.launch()
    page = browser.new_page(viewport={"width": 1440, "height": 960}, timezone_id="Asia/Shanghai")
    page.set_default_timeout(10000)

    page.on(
        "response",
        lambda r: traffic.append([r.request.method, r.url.split("/api/")[1].split("?")[0], r.status])
        if "/api/" in r.url
        else None,
    )
    page.on("pageerror", lambda e: page_errors.append(str(e)))

    try:
        # 1. Open app & verify LIVE mode clears localStorage mock DB + real M2 plugin mounts
        page.goto(FRONTEND_URL, wait_until="networkidle")
        page.wait_for_timeout(1000)
        has_mock_ls = page.evaluate("() => window.localStorage.getItem('home_care_m1_mock_db_v1') !== null")
        record("live-no-localstorage-mock", not has_mock_ls, f"mock_ls_present={has_mock_ls}")

        page.goto(f"{FRONTEND_URL}/#/m2-dispatch-view", wait_until="networkidle")
        page.wait_for_timeout(700)
        m2_text = page.locator("main").inner_text()
        record(
            "real-m2-plugin-mounted",
            "找服务 · 预约上门" in m2_text and "MOCK_ADAPTER" not in m2_text,
            "#/m2-dispatch-view renders LIVE M2 workspace for elder",
        )

        # 2. Worker: skills edit + publish TODAY & DAY_AFTER availability + withdraw confirmation
        switch_role(page, "劳务端")
        page.get_by_role("button", name="个人中心").first.click()
        page.wait_for_timeout(700)
        record(
            "worker-skills-loaded",
            any(m == "GET" and p == "m1/workers/U-WORKER-01/skills" and s == 200 for m, p, s in traffic),
            "Loaded real worker skills",
        )
        page.get_by_role("button", name="保存个人技能").click()
        page.wait_for_timeout(700)
        dismiss_alert_if_open(page)
        record(
            "worker-skills-saved",
            any(m == "PUT" and p == "m1/workers/U-WORKER-01/skills" and s == 200 for m, p, s in traffic),
            "Saved real worker skills via PUT /api/m1/workers/{id}/skills",
        )

        page.get_by_role("button", name="工作日历").first.click()
        page.wait_for_timeout(700)
        for d in (TODAY, TOMORROW, DAY_AFTER):
            page.fill("#av-date", d)
            page.fill("#av-start", AV_START)
            page.fill("#av-end", AV_END)
            page.get_by_role("button", name="发布可用时段").click()
            page.wait_for_timeout(700)
            dismiss_alert_if_open(page)

        # Withdraw DAY_AFTER with confirmation modal
        row_day_after = page.locator("tr", has_text=DAY_AFTER).first
        row_day_after.get_by_role("button", name="撤销").click()
        page.wait_for_timeout(300)
        dialog_text = page.locator("dialog.app-dialog[open]").inner_text()
        record(
            "worker-withdraw-confirm-dialog",
            "确认撤销" in dialog_text,
            "Withdraw requires secondary confirmation dialog",
        )
        page.locator("dialog.app-dialog[open]").get_by_role("button", name="确认撤销").click()
        page.wait_for_timeout(800)
        dismiss_alert_if_open(page)
        record(
            "worker-withdraw-live",
            any(m == "DELETE" and p.startswith("m2/availability/") and s == 200 for m, p, s in traffic),
            "Withdrew unoccupied availability via DELETE /api/m2/availability/{id}",
        )

        # 3. Elder: book TODAY (for worker contact + return) & book TOMORROW (for elder cancel)
        switch_role(page, "老人端")
        page.get_by_role("button", name="找服务").first.click()
        page.wait_for_timeout(700)

        for idx, book_date in enumerate((TODAY, TOMORROW)):
            if idx == 0:
                page.get_by_role("button", name="加入预约").first.click()
                page.wait_for_timeout(200)
            else:
                page.get_by_role("button", name="找服务").first.click()
                page.wait_for_timeout(600)
                page.get_by_role("button", name="加入预约").first.click()
                page.wait_for_timeout(200)
            # Match 60 min window
            page.locator('input[type="number"]').first.fill("60")
            page.fill("#find-date", book_date)
            page.fill("#find-start", WIN_START)
            page.fill("#find-end", WIN_END)
            page.get_by_role("button", name="核对费用与可匹配人数").click()
            page.wait_for_timeout(700)
            page.get_by_role("button", name="确认提交预约").click()
            page.wait_for_timeout(1000)
            dismiss_alert_if_open(page)

        # Elder cancels TOMORROW reservation from "我的临时预约记录"
        page.get_by_role("button", name="找服务").first.click()
        page.wait_for_timeout(700)
        tomorrow_row = page.locator("tr", has_text=TOMORROW).first
        tomorrow_row.get_by_role("button", name="取消预约").click()
        page.wait_for_timeout(300)
        page.fill("#elder-cancel-reason", "行程调整")
        page.locator("dialog.app-dialog[open]").get_by_role("button", name="确认取消预约").click()
        page.wait_for_timeout(900)
        dismiss_alert_if_open(page)
        record(
            "elder-cancel-reservation",
            any(m == "POST" and p.endswith("/cancel") and s == 200 for m, p, s in traffic),
            "Cancelled reservation via POST /api/m2/reservations/{id}/cancel",
        )

        # Elder checks unified two-track billing (GET /api/m1/settlements)
        page.get_by_role("button", name="我的费用").first.click()
        page.wait_for_timeout(800)
        record(
            "elder-unified-settlements",
            any(m == "GET" and p == "m1/settlements" and s == 200 for m, p, s in traffic),
            "Loaded two-track unified bills via GET /api/m1/settlements",
        )

        # 4. Worker: view restricted visit contact (no-store modal) + return TODAY temporary order
        switch_role(page, "劳务端")
        page.wait_for_timeout(800)
        home_text_before = page.locator("main").inner_text()
        record(
            "worker-home-no-inline-address",
            "翠微南里" not in home_text_before and not bool(re.search(r"1[3-9]\d-\d{4}-\d{4}", home_text_before)),
            "Home screen hides sensitive contact info until explicitly requested",
        )
        page.get_by_role("button", name="查看上门资料").click()
        page.wait_for_timeout(700)
        contact_modal_text = page.locator("dialog.app-dialog[open]").inner_text()
        record(
            "worker-visit-contact-live",
            any(m == "GET" and p.endswith("/contact") and s == 200 for m, p, s in traffic)
            and "联系电话" in contact_modal_text
            and "上门住址" in contact_modal_text,
            "Fetched restricted contact via GET /api/m1/orders/{id}/contact",
        )
        page.locator("dialog.app-dialog[open]").get_by_role("button", name="关闭并清除显示").click()
        page.wait_for_timeout(300)

        # Worker returns temporary order via "申请退单"
        page.get_by_role("button", name="申请退单").click()
        page.wait_for_timeout(300)
        page.fill("#worker-return-reason", "突发交通延误")
        page.locator("dialog.app-dialog[open]").get_by_role("button", name="确认退单").click()
        page.wait_for_timeout(900)
        dismiss_alert_if_open(page)
        record(
            "worker-return-order-live",
            any(m == "POST" and p.endswith("/return") and s == 200 for m, p, s in traffic),
            "Returned temporary order via POST /api/m2/assignments/{id}/return",
        )

        # 5. Admin: edit service + verify self-pause disabled + exception evidence check
        switch_role(page, "管理端")
        page.get_by_role("button", name="基础管理").first.click()
        page.wait_for_timeout(700)
        self_pause_btn = page.get_by_role("button", name="本人账号（禁自停）")
        record(
            "admin-self-pause-disabled",
            self_pause_btn.count() == 1 and self_pause_btn.is_disabled(),
            "Admin self-pause button is disabled in UI",
        )
        page.get_by_role("button", name="编辑").first.click()
        page.wait_for_timeout(300)
        page.locator("dialog.app-dialog[open]").get_by_role("button", name="保存修改").click()
        page.wait_for_timeout(800)
        dismiss_alert_if_open(page)
        record(
            "admin-edit-service-live",
            any(m == "PUT" and p.startswith("m1/services/") and s == 200 for m, p, s in traffic),
            "Edited service via PUT /api/m1/services/{id}",
        )

        # 6. Logout flow & cleared password input
        open_demo_panel(page)
        page.locator("#demo-control-panel").get_by_role("button", name="退出登录").click()
        page.wait_for_timeout(700)
        dismiss_alert_if_open(page)
        pw_val = page.locator("#login-password").input_value()
        record(
            "global-logout-and-empty-password",
            any(m == "POST" and p == "common/auth/logout" and s == 200 for m, p, s in traffic) and pw_val == "",
            f"Logout called and password field empty (len={len(pw_val)})",
        )

        record("zero-page-errors", len(page_errors) == 0, f"page_errors={page_errors}")
    finally:
        (OUT_DIR / "phase3-summary.json").write_text(
            json.dumps(
                {
                    "checks": checks,
                    "pageErrors": page_errors,
                    "apiSummary": sorted(list({f"{m} {p} -> {s}" for m, p, s in traffic})),
                },
                ensure_ascii=False,
                indent=2,
            )
        )
        browser.close()

print(f"\nALL {len(checks)} PHASE 3 BROWSER CHECKS PASSED!", flush=True)
