"""Move tracked files from the original Home-Care layout; dry-run by default."""
import argparse
import json
import re
import subprocess
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('--apply', action='store_true')
args = parser.parse_args()
files = subprocess.check_output(['git', 'ls-files', '-z']).decode().split('\0')[:-1]
areas = {'m1': 'platform', 'm2': 'dispatch', 'm3': 'fulfillment', 'm4': 'agreement'}
core_layers = {'api': 'common.api', 'auth': 'auth', 'config': 'config',
               'contract': 'contract', 'contract.visit': 'contract.visit', 'spi': 'spi'}
packages = {'com.homecare.core.' + old: 'com.homecare.' + new for old, new in core_layers.items()}
classes = {}
paths = {}


def legacy_source(path):
    return path.startswith(('backend/core/', 'backend/modules/', 'frontend/shell/', 'frontend/modules/')) or re.match(r'tests/m\d_\w+/src/', path)


legacy = [path for path in files if legacy_source(path)]
if not legacy:
    print('Already migrated; no original files found.')
    raise SystemExit(0)
missing = [path for path in legacy if not Path(path).is_file()]
if missing:
    manifest = Path('scripts/migration/mapping.json')
    if len(missing) == len(legacy) and manifest.is_file():
        previous = json.loads(manifest.read_text())['paths']
        if all(new is None or Path(new).is_file() for new in previous.values()):
            print('Already migrated; manifest targets exist.')
            raise SystemExit(0)
    raise ValueError(f'Incomplete original tree: {missing}')

for old in legacy:
    path = Path(old)
    if path.name == '.gitkeep':
        if path.read_bytes():
            raise ValueError(f'Non-empty placeholder: {old}')
        paths[old] = None
        continue
    if old.startswith('frontend/shell/'):
        paths[old] = old.replace('frontend/shell/', 'frontend/', 1)
        continue
    if old.startswith('frontend/modules/'):
        area = areas[path.parts[2][:2]]
        paths[old] = str(Path('frontend/src/views') / area / Path(*path.parts[3:]))
        continue
    if old == 'backend/core/pom.xml':
        paths[old] = 'backend/pom.xml'
        continue
    suffix = old[old.index('/src/') + 1:]
    if path.suffix == '.java':
        package = re.search(r'^package ([\w.]+);', path.read_text(), re.M)[1]
        if package == 'com.homecare.core':
            if path.name != 'HomeCareApplication.java':
                raise ValueError(f'Unmapped core class: {old}')
            destination = 'com.homecare'
        elif package in packages:
            destination = packages[package]
        elif match := re.fullmatch(r'com\.homecare\.(m[1-4])(?:\.(\w+))?', package):
            layer = {None: 'spi', 'web': 'controller', 'store': 'repository'}.get(match[2], match[2])
            if layer not in {'spi','controller','repository','service','mapper','entity','domain','config','stub'}:
                raise ValueError(f'Unmapped package: {package}')
            destination = f'com.homecare.{layer}.{areas[match[1]]}'
            packages[package] = destination
        else:
            raise ValueError(f'Unmapped package: {package}')
        original_class = f'{package}.{path.stem}'
        if original_class in classes:
            raise ValueError(f'Duplicate original class: {original_class}')
        classes[original_class] = f'{destination}.{path.stem}'
        suffix = suffix.split('/java/')[0] + '/java/' + destination.replace('.', '/') + '/' + path.name
    paths[old] = 'backend/' + suffix

seen = {path.casefold(): path for path in files if path not in paths}
for old, new in paths.items():
    if new is None:
        continue
    key = new.casefold()
    if key in seen or Path(new).exists():
        raise ValueError(f'Collision: {old}, {seen.get(key)}, {new}')
    seen[key] = old
if len(set(classes.values())) != len(classes):
    raise ValueError('Java class collision')
replacements = {**packages, **classes}
pattern = re.compile(r'(?<![\w.])(?:' + '|'.join(map(re.escape, sorted(replacements, key=len, reverse=True))) + r')(?![\w])')


def rewrite(data):
    return pattern.sub(lambda match: replacements[match[0]], data).replace('package com.homecare.core;', 'package com.homecare;')


print(f'{len(paths)} paths, {len(classes)} Java classes, {len(packages)} packages; no conflicts')
if not args.apply:
    raise SystemExit(0)
for old, new in paths.items():
    path = Path(old)
    if new is None:
        path.unlink()
        continue
    destination = Path(new)
    destination.parent.mkdir(parents=True, exist_ok=True)
    path.rename(destination)
    if destination.suffix in ('.java', '.xml', '.imports', '.yml'):
        destination.write_bytes(rewrite(destination.read_bytes().decode()).encode())
for file in files:
    if file.startswith(('tests/e2e/', 'contracts/shared/development-kit/')) and file.endswith('.java'):
        path = Path(file)
        path.write_bytes(rewrite(path.read_bytes().decode()).encode())
manifest = Path('scripts/migration/mapping.json')
manifest.parent.mkdir(parents=True, exist_ok=True)
manifest.write_text(json.dumps({'paths':paths, 'classes':classes, 'packages':packages}, indent=2) + '\n')
