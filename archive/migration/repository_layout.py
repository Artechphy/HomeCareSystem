"""Initial bulk move from clean c6f718f. Later link fixes and export tooling are in the Git diff.
Run from the repository root with this file outside the tree. Not an upgrade command.
"""
from pathlib import Path as P
import os,re,subprocess
def git(*args):
    return subprocess.check_output(['git',*args]).decode()
if not git('rev-parse','HEAD').startswith('c6f718f') or git('status','--porcelain'):
    raise SystemExit("Expected a clean c6f718f checkout")
files=git('ls-files','-z').strip('\0').split('\0')
db='backend/src/main/resources/db'
kit='harness/tests/contracts'
domains=dict(zip('m1_platform m2_dispatch m3_fulfillment m4_contract'.split(),'platform dispatch fulfillment agreement'.split()))
moves={
 'contracts/shared/development-kit':kit,
 'contracts':'docs/contracts',
 'database':db,
 'scripts/migration':'archive/migration/physical',
 'scripts/check-ownership.sh':'harness/scripts/check-ownership.sh',
 'tests/e2e':'harness/tests/e2e',
 'tests/m2_dispatch':'harness/tests/integration/dispatch',
 'tests/m1_platform/verify_pg16_constraints.sql':'harness/tests/database/platform/03_verify_constraints.sql',
 'tests':'harness/tests',
 'report/raw':'archive/reports/modules',
 'report/00-control/template':'report/templates',
 'report/00-control/figure-table-registry.md':'report/assets/figure-table-registry.md',
 'report/00-control':'report',
 'archive/report-20261222':'archive/reports/20261222',
 'archive/docs':'archive/design',
 'archive/skills':'archive/tools',
 'docs/decisions.md':'docs/decisions/README.md',
 'docs/adr/README.md':'docs/decisions/review.md',
 'docs/adr':'docs/decisions',
 'docs/business/three-portals':'docs/design/three-portals',
 'docs/business/three-portals.md':'docs/design/three-portals.md',
}
for old,new in domains.items():
    moves['database/'+old]=db+'/'+new
    moves['database/'+old+'/03_verify_constraints.sql']='harness/tests/database/'+new+'/03_verify_constraints.sql'
    moves['contracts/'+old.replace('_','-')]='docs/contracts/'+new
def dest(s):
    for a in sorted(moves,key=len,reverse=True):
        if s==a or s.startswith(a+'/'):
            return moves[a]+s[len(a):]
    return s
def link(match):
    href=match[1]
    if '://' in href or href.startswith(('#','mailto:')):return match[0]
    raw,sep,anchor=href.partition('#')
    target=os.path.normpath(os.path.join(os.path.dirname(src),raw))
    if src.startswith('archive/docs/') and not P(target).exists():
        target=os.path.normpath(os.path.join(os.path.dirname(src[8:]),raw))
        if target.startswith('docs/baseline'):target='archive/'+target
    target=dest(target)
    path=os.path.relpath(target,os.path.dirname(dst) or '.')
    return ']('+path+('/' if raw.endswith('/') else '')+sep+anchor+')'
def update_text(text):
    refs=[]
    def stash(m):
        refs.append(link(m))
        return f'@@LINK{len(refs)-1}@@'
    text=re.sub(r'\]\(([^)]+)\)',stash,text)
    if not src.startswith(('archive/','contracts/shared/development-kit/')):
        paths={k:v for k,v in moves.items() if k not in ('contracts','database','tests')}
        paths.update({'contracts/': 'docs/contracts/', 'database/':db+'/', 'tests/':'harness/tests/'})
        pattern=r'(?<![\w/.-])('+'|'.join(map(re.escape,sorted(paths,key=len,reverse=True)))+r')'
        text=re.sub(pattern,lambda m:paths[m[0]],text)
    for i,x in enumerate(refs):text=text.replace(f'@@LINK{i}@@',x)
    return text
for src in files:
    dst=dest(src)
    p=P(src); q=P(dst)
    if p.name=='.gitkeep':
        assert p.stat().st_size==0
        p.unlink()
        continue
    if dst!=src:
        assert not q.exists(),dst
        q.parent.mkdir(parents=True,exist_ok=True)
        p.rename(q)
    if src.endswith('.md') and not src.startswith(('report/raw/','harness/evidence/','archive/skills/','archive/report-','.agents/skills/home-care-merge/')):
        q.write_text(update_text(q.read_text()))
for folder in ('archive','docs','report','tests','database','scripts','contracts'):
    for d in [*sorted((p for p in P(folder).rglob('*') if p.is_dir()),reverse=True),P(folder)]:
        if d.exists() and not any(d.iterdir()):d.rmdir()
def edit(path,*pairs):
    p=P(path);s=p.read_text()
    for a,b in pairs:
        if a not in s:raise ValueError((path,a))
        s=s.replace(a,b)
    p.write_text(s)
edit('.gitignore',('assets/\n!/report/assets/','/docs/design/style/'),('docs/report/ or tests/*/evidence/','report/assets/ or harness/evidence/'))
if P('assets/style').exists():
    assert not P('docs/design/style').exists()
    P('assets/style').rename('docs/design/style')
    if not any(P('assets').iterdir()):P('assets').rmdir()
for p in P('backend/src/test').rglob('*IntegrationTest.java'):
    s=p.read_text().replace('database/m1_platform',db+'/platform').replace('database/" + module',db+'/" + module')
    for a,b in domains.items():s=s.replace('sqlFile("'+a+'"','sqlFile("'+b+'"')
    p.write_text(s)
for p in P('backend/src/main/java').rglob('*.java'):
    s=p.read_text()
    if 'contracts/shared/' in s:
        p.write_text(s.replace('contracts/shared/development-kit/',kit+'/').replace('contracts/shared/shared-contract.md','docs/contracts/shared/shared-contract.md'))
edit('harness/scripts/run.py',
 ('("m1_platform", "m2_dispatch", "m3_fulfillment", "m4_contract")','("platform", "dispatch", "fulfillment", "agreement")'),
 ('!= "m1_platform"','!= "platform"'),
 ('ROOT / "database" / module',f'ROOT / "{db}" / module'),
 ('        if not schema.exists() and not seed.exists():\n            continue\n',''),
 ('contracts/shared/development-kit',kit),
 ('for path in sorted((ROOT / "database").glob("*/03_verify_constraints.sql")):',
  'for module in MODULES:\n        path = ROOT / "harness/tests/database" / module / "03_verify_constraints.sql"'),
 ('tests/m2_dispatch','harness/tests/integration/dispatch'),('tests/e2e/','harness/tests/e2e/'))
for p in P('harness/tests/e2e').glob('*.py'):
    p.write_text(p.read_text().replace('resolve().parents[2]','resolve().parents[3]'))
edit('harness/tests/e2e/MergeHttpValidation.java',('tests/e2e/','harness/tests/e2e/'))
edit('harness/tests/database/platform/03_verify_constraints.sql',('tests/m1_platform/verify_pg16_constraints.sql','harness/tests/database/platform/03_verify_constraints.sql'))
p=P('harness/tests/integration/dispatch/run_m2_test.py')
s=p.read_text()
p.write_text(s[:s.index('测试文件位于')]+'从仓库或 HOME_CARE_REPO 定位测试依赖。\n'+s[s.index('自动探测'):s.index('# 测试文件已')]+'''
ROOT = Path(os.environ["HOME_CARE_REPO"]) if os.environ.get("HOME_CARE_REPO") else HERE.parents[3]
KIT = ROOT / "harness/tests/contracts"
'''+s[s.index('M2SRC ='):])
edit(kit+'/verification/verify.py',('archive/docs/','archive/design/'),('docs/adr','docs/decisions'))
edit(kit+'/verification/run.sh',('bash scripts/check-ownership.sh','bash harness/scripts/check-ownership.sh'))
edit('harness/scripts/check_links.py',
 ('"docs", "contracts", "database", ".agent"',f'"docs", "{db}", ".agent"'),
 ('"00-control", "chapters"','"templates", "chapters"'),
 ('report / "raw/m4-contract/worklog"','root / "archive/reports/modules/m4-contract/worklog"'),
 ('report / "00-control/','report / "assets/'))
edit('harness/scripts/check_ownership.py',('scripts/check-ownership.sh','harness/scripts/check-ownership.sh'))

p=P('harness/scripts/check-ownership.sh')
s=p.read_text()
for a,b in domains.items():
    s=s.replace(f'"database/{a}/',f'"{db}/{b}/').replace(f'"contracts/{a.replace("_","-")}/',f'"docs/contracts/{b}/')
    s=s.replace(f'"tests/{a}/"',f'"harness/tests/integration/{b}/" "harness/tests/database/{b}/"')
s=s.replace('"tests/e2e/"','"harness/tests/e2e/"').replace('"scripts/"','"harness/scripts/"').replace('"contracts/"','"docs/contracts/"').replace('"tests/"','"harness/tests/"').replace('"database/"','"backend/src/main/resources/db/"')
s=s.replace('      "database/schema/"\n','')
s=s.replace('  fix/integration-physical-unification)', '''  fix/integration-repository-layout)
    ROLE_LABEL="Approved repository layout migration"
    ALLOWED_PATTERNS=(
      "database/" "contracts/" "tests/" "scripts/" "docs/" "archive/" "harness/"
      "report/" "backend/src/main/resources/db/" "AGENTS.md" "README.md" ".gitignore"
      ".agents/skills/home-care-report/SKILL.md" ".agents/skills/home-care-acceptance/SKILL.md"
      "backend/src/test/java/com/homecare/spi/platform/M1PlatformIntegrationTest.java"
      "backend/src/test/java/com/homecare/spi/fulfillment/M3FulfillmentIntegrationTest.java"
      "backend/src/test/java/com/homecare/service/agreement/M4ContractIntegrationTest.java"
      "backend/src/main/java/com/homecare/domain/fulfillment/M3Error.java"
      "backend/src/main/java/com/homecare/controller/fulfillment/M3Controller.java"
      "backend/src/main/java/com/homecare/controller/agreement/M4Controller.java"
      "backend/src/main/java/com/homecare/controller/agreement/M4Views.java"
    )
    ;;
  fix/integration-physical-unification)''')
p.write_text(s)
P('archive/migration/repository_layout.py').write_bytes(P(__file__).read_bytes())


# Resolve historical relative Markdown links without changing their labels or snapshots.
aliases={
 'archive/reports/chapters':'report/chapters',
 'archive/reports/baseline':'archive/design/baseline',
 'archive/reports/adr':'docs/decisions',
 'archive/reports/git-branch-handbook.md':'docs/git-branch-handbook.md',
 'archive/contracts/m1-platform':'docs/contracts/platform',
 'archive/contracts':'docs/contracts',
 'archive/database/m1_platform':'backend/src/main/resources/db/platform',
 'archive/frontend/modules/m1_platform':'frontend/src/views/platform',
 'archive/frontend/shell':'frontend',
 'archive/backend/modules/m1_platform':'backend/src/main/java/com/homecare',
 'archive/backend/core/pom.xml':'backend/pom.xml',
 'archive/docker-compose.yml':'docker-compose.yml',
 'archive/tests/m1_platform/verify_pg16_constraints.sql':'harness/tests/database/platform/03_verify_constraints.sql',
 'archive/tests/m1_platform/src/test/java/com/homecare/m1':'backend/src/test/java/com/homecare/spi/platform',
 'archive/tests/m1_platform/src/test/java/com/homecare/core/auth':'backend/src/test/java/com/homecare/auth',
 'docs/baseline':'archive/design/baseline',
 'docs/critical-path.md':'archive/design/critical-path.md',
 'contracts/m4-contract':'docs/contracts/agreement',
 'database/m4_contract':'backend/src/main/resources/db/agreement',
 '../contracts/m4-contract':'docs/contracts/agreement',
 '../database/m4_contract':'backend/src/main/resources/db/agreement',
}
def relink(m):
    href=m[1]
    path,hashmark,anchor=href.partition('#')
    target=os.path.normpath(p.parent/path)
    if '://' in path or P(target).exists():return m[0]
    for old,new in aliases.items():
        if target==old or target.startswith(old+'/'):
            fixed=new+target[len(old):]
            assert P(fixed).exists(),fixed
            return ']('+os.path.relpath(fixed,p.parent)+hashmark+anchor+')'
    return m[0]
for p in P('archive').rglob('*.md'):
    s=p.read_text()
    updated=re.sub(r'\]\(([^)]+)\)',relink,s)
    if s!=updated:p.write_text(updated)
