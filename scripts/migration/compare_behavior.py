"""Compare actual Harness and browser observations, preserving random-ID identity."""
import argparse
import json
import hashlib
import re
import zipfile
from collections import Counter
from pathlib import Path

parser = argparse.ArgumentParser()
for name in ('before_check','after_check','before_verify','after_verify','before_browser','after_browser','before_jar','after_jar'):
    parser.add_argument(name,type=Path)
args = parser.parse_args()

classes = json.loads(Path('scripts/migration/mapping.json').read_text())['classes']

def test_counts(path):
    pattern = r'Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+).*? -- in ([\w.]+)'
    return {classes.get(name,name):[int(n) for n in (run,fail,error,skip)] for run,fail,error,skip,name in re.findall(pattern,(path/'maven.log').read_text())}

def scenario(path):
    ids={}
    def normalize_id(match):
        value=match[0]
        if value not in ids:
            ids[value]=f'ORDER_{len(ids)+1}'
        return ids[value]
    lines=[]
    for line in path.read_text().splitlines():
        if re.match(r'^(PASS |SCENARIO |GET |POST |PATCH |PUT |DELETE )',line):
            line=re.sub(r' traceId=[0-9a-f]+','',line)
            lines.append(re.sub(r'\bO[0-9a-f]{20}\b',normalize_id,line))
    return lines

def dependencies(path):
    with zipfile.ZipFile(path) as archive:
        return {p.removeprefix('BOOT-INF/lib/'):hashlib.sha256(archive.read(p)).hexdigest()
                for p in sorted(archive.namelist()) if p.startswith('BOOT-INF/lib/') and p.endswith('.jar')}


def compiled_types(path):
    with zipfile.ZipFile(path) as archive:
        names = [p.removeprefix('BOOT-INF/classes/').removesuffix('.class').replace('/','.')
                 for p in archive.namelist() if p.startswith('BOOT-INF/classes/com/homecare/') and p.endswith('.class')]
    return {classes.get(name.split('$')[0], name.split('$')[0]) + ('$' + name.split('$',1)[1] if '$' in name else '') for name in names}


old_tests,new_tests = map(test_counts,(args.before_check,args.after_check))
assert old_tests==new_tests and old_tests
old_deps,new_deps=map(dependencies,(args.before_jar,args.after_jar))
assert old_deps==new_deps
old_types,new_types=map(compiled_types,(args.before_jar,args.after_jar))
assert old_types==new_types
scenarios={}
for name in ('E1','E4','E7'):
    old,new=[scenario(p/f'{name}.log') for p in (args.before_verify,args.after_verify)]
    assert old==new and old, f'{name} differs'
    scenarios[name]={'assertions':sum(s.startswith('PASS ') for s in old),'http_requests':sum(' HTTP ' in s for s in old),'same_normalized_trace':True,'observations':old}
for field in ('before_verify','after_verify'):
    scenarios[field]={key:value['status'] for key,value in json.loads((getattr(args,field)/'result.json').read_text())['results'].items()}
assert scenarios['before_verify']==scenarios['after_verify']
old_browser,new_browser=[json.loads((p/'result.json').read_text()) for p in (args.before_browser,args.after_browser)]
normalize=lambda s:re.sub(r'TraceId:? [0-9a-f]{32}', 'TraceId <generated>',s)
assert old_browser['snapshots'].keys()==new_browser['snapshots'].keys()
pages={name:normalize(text)==normalize(new_browser['snapshots'][name]) for name,text in old_browser['snapshots'].items()}
assert all(pages.values()) and old_browser['errors']==new_browser['errors']==[]
# Compare endpoint/status coverage; request multiplicities can vary with frontend polling and React effects.
old_requests,new_requests=[Counter(tuple(r) for r in b['requests']) for b in (old_browser,new_browser)]
assert set(old_requests)==set(new_requests)
old_domain,new_domain=[(p/'m2-domain.log').read_text().splitlines() for p in (args.before_check,args.after_check)]
assert old_domain==new_domain
domain_count = sum(line.startswith('PASS T') for line in old_domain)
print(json.dumps({'maven_tests':old_tests,'runtime_dependencies':old_deps,'compiled_application_types':len(old_types),'m2_domain_assertions':domain_count,'scenarios':scenarios,'browser_pages':pages,'browser_errors':[],'browser_requests':[{'method':k[0],'path':k[1],'status':k[2],'before_count':old_requests[k],'after_count':new_requests[k]} for k in sorted(old_requests)]},ensure_ascii=False,indent=2))
