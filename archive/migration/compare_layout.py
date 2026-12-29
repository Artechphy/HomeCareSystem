"""Compare c6f718f with the relocated checkout. Give both roots and UTC run prefixes."""
from pathlib import Path
import sys, json, re, zipfile, hashlib
from collections import Counter

before, after, old_prefix, new_prefix = sys.argv[1:]
before, after = Path(before), Path(after)


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def backend(root):
    with zipfile.ZipFile(next((root/'backend/target').glob('home-care-*.jar'))) as jar:
        return {f: hashlib.sha256(jar.read(f)).digest() for f in jar.namelist()
                if f.startswith('BOOT-INF/') and not f.endswith('/')}


def frontend(root):
    path = root/'frontend/dist'
    return {str(p.relative_to(path)): p.read_bytes() for p in path.rglob('*') if p.is_file()}


def observations(root, prefix):
    runs = root/'harness/evidence/runs'
    check = sorted(runs.glob(prefix+'*-check'))[-1]
    verify = sorted(runs.glob(prefix+'*-verify-all'))[-1]
    result = json.loads((verify/'result.json').read_text())['results']
    require(json.loads((check/'result.json').read_text())['results']['check']['status']=='passed', 'check')
    tests = re.findall(r'Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+).*? -- in ([\w.]+)',
                       (check/'maven.log').read_text())
    require(sum(int(x[0]) for x in tests)==48 and all(x[1:4]==('0','0','0') for x in tests), 'Maven')
    require('PASS=25 FAIL=0' in (check/'m2-domain.log').read_text(),'dispatch domain')
    ui = json.loads((runs/'layout-ui/verify-summary.json').read_text())
    checks = [(row['check'],row['passed']) for row in ui['checks']]
    require(len(checks)==43 and all(v for _,v in checks) and not ui['pageErrors'],'browser')
    data = {'maven': sorted(tests), 'ui':checks}
    for scenario in ['E'+str(i) for i in range(1,8)]:
        text = (verify/(scenario+'.log')).read_text()
        ids = {}
        def normalize(match):
            key = match.group()
            return ids.setdefault(key, key[0]+str(len(ids)))
        http = []
        for line in text.splitlines():
            if re.match('^(GET|POST|DELETE|PUT|PATCH) ', line):
                line = re.sub(r' traceId=[0-9a-f]+','',line)
                http.append(re.sub(r'\b[OCHBK][a-f0-9]{16,20}\b',normalize,line))
        require(http,scenario+' HTTP')
        assertions = re.findall(r'^(?:PASS |SCENARIO |Exception in thread ).*',text,re.M)
        data[scenario] = {'status':result[scenario]['status'],'http':http,'assertions':assertions}
    return data


a,b=backend(before),backend(after)
require(all(b.get(k)==v for k,v in a.items()),'backend changed')
extra = b.keys()-a.keys()
require(len(extra)==11 and all(f.startswith('BOOT-INF/classes/db/') for f in extra),'unexpected JAR additions')
require(frontend(before) and frontend(before)==frontend(after),'frontend changed')
print('Identical:',len(a),'JAR entries,',len(frontend(before)),'frontend files')
for old, new in zip(['m1_platform','m2_dispatch','m3_fulfillment','m4_contract'],
                    ['platform','dispatch','fulfillment','agreement']):
    for name in ('01_schema.sql','02_seed.sql'):
        require((before/'database'/old/name).read_bytes()==(after/'backend/src/main/resources/db'/new/name).read_bytes(), name)
a,b=observations(before,old_prefix),observations(after,new_prefix)
for key in a:
    if key.startswith('E'):
        print(key,a[key]['status'],b[key]['status'],len(a[key]['http']),len(b[key]['http']))
        for field in ('http','assertions'):
            if a[key][field]!=b[key][field]:
                print(key,field,'different; same multiset:',Counter(a[key][field])==Counter(b[key][field]))
    elif a[key]!=b[key]:
        print('Different:',key)
require(a==b,'Observations differ')
print('PASS matching Maven, dispatch, browser and scenario observations')
