"""Run identical read-only Spring inventories against two clean-build jars via Harness PG16."""
import argparse
import fcntl
import json
import re
import sys
import zipfile
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('baseline_jar',type=Path)
parser.add_argument('current_jar',type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]
sys.path.insert(0,str(root/'harness/scripts'))
import run as harness
mapping = json.loads((root/'scripts/migration/mapping.json').read_text())
classes = mapping['classes']
pattern = re.compile('|'.join(map(re.escape,sorted(classes,key=len,reverse=True))))

def collect(jar, label, app, state, evidence):
    work = evidence/label
    work.mkdir()
    with zipfile.ZipFile(jar) as bundle:
        bundle.extractall(work, [n for n in bundle.namelist() if n.startswith(('BOOT-INF/lib/','BOOT-INF/classes/','META-INF/spring/'))])
    classpath = f'{work}/BOOT-INF/classes:{work}/BOOT-INF/lib/*'
    db = harness.fresh_db(state)
    env = harness.test_env(state, db)
    harness.logged(['javac','-cp',classpath,'-d',str(work),str(root/'scripts/migration/RuntimeInventory.java')],evidence/f'{label}-compile.log',env=env)
    log = evidence/f'{label}.log'
    harness.logged(['java','-cp',f'{work}:{classpath}','RuntimeInventory',app],log,env=env)
    import shutil
    shutil.rmtree(work)
    lines = [line.removeprefix('INVENTORY ') for line in log.read_text().splitlines() if line.startswith('INVENTORY ')]
    if label=='before': lines=[pattern.sub(lambda m:classes[m[0]],line) for line in lines]
    return set(lines)

harness.RUNTIME.mkdir(mode=0o700,parents=True,exist_ok=True)
with (harness.RUNTIME/'lock').open('w') as lock:
    fcntl.flock(lock,fcntl.LOCK_EX)
    state=harness.read_state()
    evidence,_=harness.proof('architecture-runtime-diff')
    old=collect(args.baseline_jar,'before','com.homecare.core.HomeCareApplication',state,evidence)
    new=collect(args.current_jar,'after','com.homecare.HomeCareApplication',state,evidence)
    result={'before':{kind:sum(s.startswith(kind+' ') for s in old) for kind in ('ROUTE','BEAN','MAPPER','STATEMENT')},'after':{kind:sum(s.startswith(kind+' ') for s in new) for kind in ('ROUTE','BEAN','MAPPER','STATEMENT')},'removed':sorted(old-new),'added':sorted(new-old)}
    (evidence/'result.json').write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result,indent=2)); print(evidence)
    sys.exit(bool(old-new or new-old))
