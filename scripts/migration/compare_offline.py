"""Compare fallback UI from two existing production distributions, without a backend."""
import argparse
from functools import partial
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
import json
from pathlib import Path
from threading import Thread
from playwright.sync_api import sync_playwright

parser=argparse.ArgumentParser()
parser.add_argument('before', type=Path)
parser.add_argument('after', type=Path)
parser.add_argument('out', type=Path)
args=parser.parse_args()
args.out.mkdir(parents=True,exist_ok=True)
results={}
with sync_playwright() as playwright:
    browser=playwright.chromium.launch()
    for label, dist in [('before',args.before),('after',args.after)]:
        server=ThreadingHTTPServer(('127.0.0.1',0),partial(SimpleHTTPRequestHandler,directory=str(dist)))
        thread=Thread(target=server.serve_forever,daemon=True); thread.start()
        page=browser.new_page(viewport={'width':1440,'height':900}); errors=[]
        page.on('pageerror',lambda exc:errors.append(str(exc)))
        try:
            page.goto(f'http://127.0.0.1:{server.server_port}')
            page.wait_for_timeout(1200)
            states={'home':page.locator('body').inner_text()}
            page.get_by_role('button',name='Mock 数据视图',exact=True).click(); page.wait_for_timeout(500)
            states['registry']=page.locator('body').inner_text()
            page.screenshot(path=str(args.out/f'{label}-registry.png'),full_page=True)
            results[label]={'states':states,'errors':errors}
        finally:
            page.close(); server.shutdown(); server.server_close(); thread.join()
    browser.close()
expected = json.loads(json.dumps(results['before']))
for page,text in expected['states'].items():
    for old,new in {'frontend/modules/m2_dispatch/':'frontend/src/views/dispatch/',
                    'frontend/modules/m3_fulfillment/':'frontend/src/views/fulfillment/',
                    'frontend/modules/m4_contract/':'frontend/src/views/agreement/',
                    'frontend/modules/*/':'frontend/src/views/*/'}.items():
        text = text.replace(old,new)
    expected['states'][page] = text
assert expected == results['after'], 'Offline UI changed beyond migration path labels'
assert 'MOCK_ADAPTER' in results['after']['states']['registry'] and 'LIVE 真实模块' in results['after']['states']['registry']
(args.out/'result.json').write_text(json.dumps(results,ensure_ascii=False,indent=2))
print('Offline home and registered module modes match; no backend available')
