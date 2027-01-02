"""Run on this worktree's isolated Harness instance after `./harness/run up && ./harness/run seed`."""
from pathlib import Path
import json, re, os
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[3]
state = json.loads((root / 'harness/.runtime/state.json').read_text())
out = root / 'harness/evidence/runs' / os.environ.get('UI_RUN', 'roles')
out.mkdir(parents=True, exist_ok=True)
responses = []

with sync_playwright() as pw:
    p = pw.chromium.launch().new_page(viewport={'width': 1440, 'height': 960}, timezone_id='Asia/Shanghai')
    p.set_default_timeout(8000)
    p.on('response', lambda r: responses.append([r.request.method, r.url.split('/api/')[1].split('?')[0], r.status]) if '/api/' in r.url else None)
    p.on('pageerror', lambda e: responses.append(['error', str(e)]))

    def snap(n):
        p.wait_for_timeout(650)
        if not re.search(r'服务码\s*\d+', p.locator('body').inner_text()):
            p.screenshot(path=str(out / (n + '.png')), full_page=True)
        (out / 'requests.json').write_text(json.dumps(responses, ensure_ascii=False, indent=1))
        print(n, re.sub(r'\d{4,}', '…', p.locator('body').inner_text()[-100:]), flush=True)

    def dismiss_alert():
        dlg = p.locator('dialog.app-dialog[open]')
        if dlg.count():
            ok = dlg.get_by_role('button', name='我知道了')
            if ok.count():
                ok.first.click()
                p.wait_for_timeout(350)

    def open_demo_dock():
        trig = p.locator('.demo-dock-trigger')
        if trig.get_attribute('aria-expanded') != 'true':
            trig.click()
            p.wait_for_timeout(250)

    def switch_role(label):
        open_demo_dock()
        p.locator('#demo-control-panel').get_by_role('button', name=label, exact=True).click()
        p.wait_for_timeout(1000)
        dismiss_alert()

    def click(s):
        p.get_by_role('button', name=re.compile(s)).first.click()
        p.wait_for_timeout(500)

    def tab(s):
        p.get_by_text(s, exact=True).first.click()
        p.wait_for_timeout(500)

    try:
        p.goto('http://127.0.0.1:' + str(state['frontend']['port']), wait_until='networkidle')
        p.wait_for_timeout(1000)
        open_demo_dock()
        p.locator('#demo-control-panel').get_by_role('button', name='JWT 实名登录').first.click()
        p.wait_for_timeout(300)
        p.fill('#login-account', 'U-ELDER-01')
        p.fill('#login-password', os.environ.get('HC_ACCEPTANCE_PASSWORD', 'HomeCare@2026'))
        click('登录并签发 JWT')
        dismiss_alert()
        snap('elder')

        # Real LIVE M2 preview via 找服务
        p.locator('nav').get_by_role('button', name='找服务').first.click()
        p.wait_for_timeout(700)
        click('加入预约')
        p.locator('input[type="number"]').first.fill('120')
        p.fill('#find-date', '2027-04-10')
        p.fill('#find-start', '13:00')
        p.fill('#find-end', '15:00')
        click('核对费用与可匹配人数')
        snap('candidate')
        assert any(path.startswith('m2/') for _, path, _ in responses), "Expected live M2 API calls"

        # M4 Contract propose -> Worker consent -> Admin payroll
        click('查看固定合同')
        p.wait_for_timeout(700)
        snap('contracts')
        tab('发起签约')
        p.select_option('#m4-propose-counterparty', 'U-WORKER-01')
        p.locator('input[type=date]').first.fill('2027-04-01')
        p.locator('input[type=date]').last.fill('2027-04-30')
        p.fill('[id$="-salary"]', '2800')
        p.select_option('[id$="-item-service-0"]', 'SVC-01')
        click('预览排期')
        snap('preview')
        click('发起签约（等待')
        snap('proposed')
        dismiss_alert()

        switch_role('劳务端')
        snap('worker')
        p.locator('nav').get_by_role('button', name='固定合同').first.click()
        p.wait_for_timeout(700)
        snap('inbox')
        click('查看合同与周期日历')
        snap('consent')
        click('核对无误')
        click('确认同意并提交')
        snap('signed')
        dismiss_alert()
        p.locator('nav').get_by_role('button', name='我的任务').first.click()
        p.wait_for_timeout(600)
        snap('visits')

        switch_role('管理端')
        snap('admin')
        p.locator('nav').get_by_role('button', name='合同管理').first.click()
        p.wait_for_timeout(700)
        snap('oversight')
        tab('周期薪资与月末核算')
        snap('salary')
        p.select_option('#m4-close-contract', 'C1')
        p.fill('#m4-close-month', '2027-01')
        click('核算并生成账单')
        snap('early-close')
        if p.locator('dialog[open]').count():
            p.keyboard.press('Escape')
            p.wait_for_timeout(300)
        p.reload(wait_until='networkidle')
        p.wait_for_timeout(1000)
        snap('reload')
        p.locator('nav').get_by_role('button', name='合同管理').first.click()
        p.wait_for_timeout(700)
        snap('restored')
        assert '2027-04-01' in p.locator('body').inner_text()
        assert any(m == 'POST' and path.endswith('/decision') and status == 200 for m, path, status in responses)
        print('ROLES E2E PASSED')
    except Exception:
        snap('failure')
        print('Browser step failed. See HTTP status log.')
        raise
