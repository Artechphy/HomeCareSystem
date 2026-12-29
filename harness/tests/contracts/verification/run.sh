#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac --release 21 -encoding UTF-8 -d "$tmp" java/*.java mocks/reference/*/*.java mocks/java/*.java verification/Smoke.java
java -ea -cp "$tmp" Smoke
tsc --target ES2022 --strict --skipLibCheck --module commonjs --outDir "$tmp" typescript/*.ts
node "$tmp/smoke.js"
python3 verification/verify.py
bash verification/postgres.sh
cd ../../..
bash harness/scripts/check-ownership.sh
