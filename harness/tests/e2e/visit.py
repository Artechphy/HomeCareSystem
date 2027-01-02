"""Run via HC_BROWSER=1 ./harness/run verify E1 or E6 with Playwright installed."""
import sys, json, subprocess, tempfile, socket, time, urllib.request, os, re
from pathlib import Path
from playwright.sync_api import sync_playwright

server = sys.argv[1]
assert server.startswith('http://127.0.0.1:') and server.split(':')[-1].isdigit()
out = Path(sys.argv[2]).resolve()
front = Path('frontend').resolve()
traffic = []

with tempfile.TemporaryDirectory(dir=front) as tmp, sync_playwright() as pw:
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        port = sock.getsockname()[1]
    cfg = Path(tmp) / 'vite.config.mts'
    cfg.write_text(
        "import base from '../vite.config.ts'; export default {...base, server:{...base.server,proxy:{'/api':{target:"
        + json.dumps(server) + "}}}}"
    )
    proc = subprocess.Popen(
        ['node', 'node_modules/vite/bin/vite.js', '--config', str(cfg), '--host', '127.0.0.1', '--port', str(port), '--strictPort'],
        cwd=front
    )
    try:
        url = 'http://127.0.0.1:' + str(port)
        ready = False
        for _ in range(60):
            try:
                with urllib.request.urlopen(url + '/api/common/health', timeout=2) as r:
                    assert json.load(r)['code'] == 0
                ready = True
                break
            except OSError:
                time.sleep(0.2)
        assert ready, f"Vite proxy did not become ready at {url}"

        p = pw.chromium.launch().new_page(viewport={'width': 1400, 'height': 900}, timezone_id='Asia/Shanghai')
        p.set_default_timeout(8000)
        p.on('response', lambda r: traffic.append([r.request.method, r.url.split('/api/')[1].split('?')[0], r.status]) if '/api/' in r.url else None)

        def snap(name):
            p.wait_for_timeout(550)
            assert not p.locator('.service-code-digits,#m3-checkin-code').count()
            p.screenshot(path=str(out / (name + '.png')), full_page=True)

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

        def click(s, exact=True):
            p.get_by_role('button', name=s, exact=exact).first.click()
            p.wait_for_timeout(500)

        p.goto(url, wait_until='networkidle')
        p.wait_for_timeout(900)
        open_demo_dock()
        p.locator('#demo-control-panel').get_by_role('button', name='JWT 实名登录').first.click()
        p.wait_for_timeout(300)
        p.fill('#login-account', 'U-ELDER-01')
        p.fill('#login-password', os.environ['HC_ACCEPTANCE_PASSWORD'])
        click('登录并签发 JWT')
        dismiss_alert()

        if out.name == 'dispute':
            p.clock.set_fixed_time('2027-02-01T08:00:00+08:00')
            switch_role('管理端')
            p.locator('nav').get_by_role('button', name='工单监管').first.click()
            p.wait_for_timeout(700)
            snap('dispute')
            click('裁决')
            p.get_by_text('退回待确认', exact=False).first.click()
            p.fill('#m3-resolve-note', '核实签到签退')
            snap('resolution')
            click('确认裁决')
            dismiss_alert()

            switch_role('老人端')
            p.locator('nav').get_by_role('button', name='我的日程').first.click()
            p.wait_for_timeout(700)
            click('核对并确认完成')
            click('确认完成')
            dismiss_alert()

            switch_role('管理端')
            p.locator('nav').get_by_role('button', name='合同管理').first.click()
            p.wait_for_timeout(700)
            p.get_by_text('周期薪资与月末核算', exact=True).first.click()
            p.wait_for_timeout(600)
            snap('pending-pay')
            click('复核并确认入账金额')
            p.fill('#m4-review-amount', '2600')
            p.fill('#m4-review-reason', '争议裁定后核改')
            snap('review')
            click('提交最终复核')
            dismiss_alert()
            snap('adjusted')
        else:
            p.clock.set_fixed_time('2027-02-08T09:00:00+08:00')
            p.locator('nav').get_by_role('button', name='我的日程').first.click()
            p.wait_for_timeout(700)
            snap('pending')
            click('出示服务码')
            code = p.locator('.service-code-digits').inner_text().strip()
            p.keyboard.press('Escape')
            p.wait_for_timeout(300)

            switch_role('劳务端')
            p.locator('nav').get_by_role('button', name='我的任务').first.click()
            p.wait_for_timeout(700)
            click('输入服务码签到')
            p.fill('#m3-checkin-code', code)
            click('确认签到')
            dismiss_alert()
            snap('checked-in')

            (out / 'advance').touch()
            for _ in range(50):
                if (out / 'advanced').exists():
                    break
                time.sleep(0.1)

            p.clock.set_fixed_time('2027-02-08T11:00:00+08:00')
            p.locator('nav').get_by_role('button', name='今日工作').first.click()
            p.wait_for_timeout(400)
            p.locator('nav').get_by_role('button', name='我的任务').first.click()
            p.wait_for_timeout(700)
            click('填写说明签退')
            p.fill('#m3-checkout-summary', '完成居家保洁及衣物洗护')
            click('确认签退')
            dismiss_alert()
            snap('checked-out')

            switch_role('老人端')
            p.locator('nav').get_by_role('button', name='我的日程').first.click()
            p.wait_for_timeout(700)
            click('核对并确认完成')
            snap('confirmation')
            click('确认完成')
            dismiss_alert()
            click('评价')
            p.get_by_role('radio', name='5 星').click()
            click('提交评价')
            dismiss_alert()
            snap('rated')
    finally:
        (out / 'traffic.json').write_text(json.dumps(traffic, indent=1))
        proc.terminate()
        proc.wait(timeout=10)
