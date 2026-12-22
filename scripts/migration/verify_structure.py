"""Compare moved sources against the immutable pre-migration commit."""
import argparse
import json
import re
import subprocess
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('baseline')
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]
mapping = json.loads((root/'scripts/migration/mapping.json').read_text())
replacements = {**mapping['packages'], **mapping['classes']}
pattern = re.compile(r'(?<![\w.])(?:' + '|'.join(map(re.escape, sorted(replacements, key=len, reverse=True))) + r')(?![\w])')

def baseline(path):
    return subprocess.check_output(['git', 'show', f'{args.baseline}:{path}'], cwd=root)

java = 0
identical = 0
removed_placeholders = 0
manual = []
missing = []
for old, new in mapping['paths'].items():
    if new is None:
        assert old.endswith('.gitkeep') and not baseline(old)
        removed_placeholders += 1
        continue
    if not (root/new).is_file():
        missing.append(new)
        continue
    data = baseline(old)
    current = (root/new).read_bytes()
    if new.endswith('.java'):
        java += 1
        expected = pattern.sub(lambda m: replacements[m[0]], data.decode()).replace('package com.homecare.core;', 'package com.homecare;')
        if new.endswith('/HomeCareApplication.java'):
            expected = expected.replace('com.homecare.**.mapper', 'com.homecare.mapper')
        assert expected.encode() == current, f'Unexpected Java source difference: {new}'
    elif new.endswith('.imports'):
        assert pattern.sub(lambda m: replacements[m[0]], data.decode()).encode() == current
    elif new.endswith(('.tsx','.ts')):
        expected = data.decode().replace('@shell/', '@/')
        for old_path,new_path in {'frontend/modules/m2_dispatch/':'frontend/src/views/dispatch/',
                                  'frontend/modules/m3_fulfillment/':'frontend/src/views/fulfillment/',
                                  'frontend/modules/m4_contract/':'frontend/src/views/agreement/',
                                  'frontend/modules/*/':'frontend/src/views/*/'}.items():
            expected = expected.replace(old_path,new_path)
        expected = expected.encode()
        if expected != current:
            assert new.endswith(('moduleRegistry.ts','vite.config.ts')), f'Unexpected frontend source difference: {new}'
            manual.append(new)
    elif data != current:
        assert new.endswith(('pom.xml','tsconfig.json')), f'Unexpected resource/config change: {new}'
        manual.append(new)
    else:
        identical += 1
assert not missing, missing
actual_java = {str(p.relative_to(root)) for p in (root/'backend/src').rglob('*.java')}
expected_java = {p for p in mapping['paths'].values() if p and p.endswith('.java')}
assert actual_java == expected_java, (actual_java-expected_java, expected_java-actual_java)
assert not any((root/path).exists() for path in mapping['paths']), 'Tracked old paths remain'
print(json.dumps({'baseline':args.baseline,'tracked_paths':len(mapping['paths']), 'removed_empty_placeholders':removed_placeholders,'moved_java_files':java,'unchanged_non_java_files':identical,'explicit_config_changes':manual,'unexpected_java_changes':0,'missing_paths':missing},indent=2))
