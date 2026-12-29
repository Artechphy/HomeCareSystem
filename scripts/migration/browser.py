import sys,json,re
from pathlib import Path
from playwright.sync_api import sync_playwright
url,out=sys.argv[1:]; out=Path(out); out.mkdir(exist_ok=True)
with sync_playwright() as p:
    browser=p.chromium.launch(); page=browser.new_page(viewport={'width':1440,'height':900}); errors=[]; requests=[]; snapshots={}
    page.on('pageerror',lambda err:errors.append(str(err)))
    page.on('response',lambda r:requests.append([r.request.method,re.sub(r'^.*?/api','/api',r.url),r.status]) if '/api/' in r.url else None)
    def snap(name):
        page.wait_for_timeout(900); snapshots[name]=page.locator('body').inner_text(); page.screenshot(path=str(out/(name+'.png')),full_page=True)
    page.goto(url); page.wait_for_timeout(1800); snap('home')
    page.get_by_role('button',name='JWT 实名登录').click(); snap('login')
    page.locator('#login-account').fill('U-ELDER-01'); page.locator('#login-password').fill('HomeCare@2026'); page.get_by_role('button',name='登录并签发 JWT').click(); page.wait_for_timeout(1200)
    page.get_by_role('button',name='我知道了').click(); page.get_by_role('button',name='工单确认').click(); snap('orders')
    detail=page.get_by_role('button',name='详情',exact=True)
    if detail.count(): detail.first.click(); snap('detail'); page.keyboard.press('Escape')
    page.reload(); page.wait_for_timeout(1000); page.get_by_role('button',name='劳务端 App').click(); snap('worker')
    page.get_by_role('button',name='平台后台').click(); snap('admin')
    (out/'result.json').write_text(json.dumps({'snapshots':snapshots,'errors':errors,'requests':requests},ensure_ascii=False,indent=2))
    browser.close()
