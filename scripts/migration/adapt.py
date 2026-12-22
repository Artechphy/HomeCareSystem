"""Adapt engineering entry points after migrate.py (one-time, baseline only)."""
from pathlib import Path
import json,re
if 'build-helper-maven-plugin' not in Path('backend/pom.xml').read_text():
    print('Already adapted; standard Maven source root active.')
    raise SystemExit(0)

mapping = json.loads(Path('scripts/migration/mapping.json').read_text())
pkgs = mapping['packages']
def edit(f,fn):
 p=Path(f); p.write_bytes(fn(p.read_bytes().decode()).encode())
edit('backend/pom.xml',lambda s:re.sub(r'            <plugin>\s*<groupId>org.codehaus.mojo</groupId>.*?</plugin>\n','',s,flags=re.S))
edit('backend/src/main/java/com/homecare/HomeCareApplication.java',lambda s:s.replace('com.homecare.**.mapper','com.homecare.mapper'))
edit('frontend/vite.config.ts',lambda s:s.replace("const shellNodeModules = path.resolve(__dirname, 'node_modules');\n",'').replace("'@shell':", "'@':").replace("      '@modules': path.resolve(__dirname, '../modules'),\n",'').replace("      react: path.resolve(shellNodeModules, 'react'),\n      'react-dom': path.resolve(shellNodeModules, 'react-dom'),\n      'lucide-react': path.resolve(shellNodeModules, 'lucide-react'),\n",'').replace("    fs: {\n      allow: [path.resolve(__dirname, '..')],\n    },\n",''))
edit('frontend/tsconfig.json',lambda s:s.replace('@shell/*','@/*').replace('      "@modules/*": ["../modules/*"],\n','').replace('"src", "../modules/m1_platform"','"src"'))
display_paths = {'frontend/modules/m2_dispatch/': 'frontend/src/views/dispatch/',
                 'frontend/modules/m3_fulfillment/': 'frontend/src/views/fulfillment/',
                 'frontend/modules/m4_contract/': 'frontend/src/views/agreement/',
                 'frontend/modules/*/': 'frontend/src/views/*/'}
def adapt_view(text):
    text = text.replace('@shell/', '@/')
    for old,new in display_paths.items():
        text = text.replace(old,new)
    return text
for p in Path('frontend/src').rglob('*.tsx'):
    edit(p,adapt_view)
for p in Path('frontend/src').rglob('*.ts'): edit(p,lambda s:s.replace('@shell/','@/'))
edit('frontend/src/registry/moduleRegistry.ts',lambda s:re.sub(r'// 自动发现.*?const discoveredModules','// 自动发现业务视图插件，真实插件覆盖同 ID 的演示适配器。\nconst discoveredModules',s,flags=re.S).replace('../../../modules/*/plugin','../views/*/plugin'))
edit('tests/e2e/MergeHttpValidation.java',lambda s:s.replace('com.homecare.spi.fulfillment"','com.homecare.service.fulfillment"').replace('implementation.contains("com.homecare.spi.dispatch")','(implementation.contains("com.homecare.service.dispatch") || implementation.contains("com.homecare.config.dispatch"))'))
# Preserve original report tests and adapt a runnable copy to the new layout.
root=Path('tests/m2_dispatch'); src=Path('report/chapters/m2-dispatch/tests')
for name in ('run_m2_test.py','M2Verification.java'):
 s=(src/name).read_text();
 for old,new in sorted(pkgs.items(),key=lambda item:-len(item[0])): s=s.replace(old,new)
 s=s.replace('"backend" / "modules" / "m2_dispatch" / "src"','"backend" / "src"')
 for old,new in [('"m2" / "domain"','"domain" / "dispatch"'),('"m2" / "service"','"service" / "dispatch"'),('"m2" / "store"','"repository" / "dispatch"')]: s=s.replace(old,new)
 (root/name).write_text(s)
edit('harness/scripts/run.py',lambda s:s.replace('backend/core/src/main/java/com/homecare/core/contract','backend/src/main/java/com/homecare/contract').replace('backend/core/','backend/').replace('frontend/shell','frontend').replace('report/chapters/m2-dispatch/tests','tests/m2_dispatch').replace('# Copy historical pure-Java runner','# Copy pure-Java runner'))
