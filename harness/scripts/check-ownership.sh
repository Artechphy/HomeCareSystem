#!/usr/bin/env bash
set -euo pipefail

# Git branch ownership guard for home-care 4-member collaboration.
# Checks both uncommitted changes and commits ahead of base branch (origin/main or local main).

REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || true)"
if [[ -z "$REPO_ROOT" ]]; then
  echo "[ERROR] Not inside a Git repository." >&2
  exit 2
fi
cd "$REPO_ROOT"

BRANCH="$(git branch --show-current)"
if [[ -z "$BRANCH" ]]; then
  echo "[ERROR] Detached HEAD detected. Checkout your module branch before committing." >&2
  exit 2
fi

BASE_BRANCH=""
if [[ $# -gt 0 ]]; then
  if [[ $# -ne 2 || "$1" != "--migration-base" || "$BRANCH" != "contract/align-main-trunk" || ! "$2" =~ ^[0-9a-f]{40}$ ]]; then
    echo "[ERROR] Explicit migration base is restricted to contract/align-main-trunk and a full SHA." >&2
    exit 2
  fi
  BASE_BRANCH="$2"
  if ! git merge-base --is-ancestor "$BASE_BRANCH" HEAD; then
    echo "[ERROR] Migration base is not an ancestor of HEAD." >&2
    exit 2
  fi
elif git show-ref --verify --quiet refs/remotes/origin/main; then
  BASE_BRANCH="origin/main"
elif git show-ref --verify --quiet refs/heads/main; then
  BASE_BRANCH="main"
else
  echo "[ERROR] No main reference available; fetch origin/main." >&2
  exit 2
fi

ALLOWED_PATTERNS=()
ROLE_LABEL=""

case "$BRANCH" in
  main|develop)
    echo "[FAIL] Direct development on protected branch '$BRANCH' is prohibited." >&2
    echo "       Switch to your module branch (feat/m1-platform, feat/m2-dispatch, feat/m3-fulfillment, feat/m4-contract) or contract/align-*." >&2
    exit 1
    ;;
  feat/m1-*|fix/m1-*|docs/m1-*)
    ROLE_LABEL="Member 1 (Platform Framework)"
    ALLOWED_PATTERNS=(
      "docs/business/platform.md"
      "harness/tasks/"
      "harness/evidence/"
      "harness/status.md"
      "docs/contracts/platform/"
      "backend/src/main/resources/db/platform/"
      "backend/src/main/java/com/homecare/config/platform/"
      "backend/src/main/java/com/homecare/controller/platform/"
      "backend/src/main/java/com/homecare/service/platform/"
      "backend/src/main/java/com/homecare/mapper/platform/"
      "backend/src/main/java/com/homecare/entity/platform/"
      "backend/src/main/java/com/homecare/domain/platform/"
      "backend/src/main/java/com/homecare/repository/platform/"
      "backend/src/main/java/com/homecare/spi/platform/"
      "backend/src/main/java/com/homecare/stub/platform/"
      "backend/src/test/java/com/homecare/config/platform/"
      "backend/src/test/java/com/homecare/controller/platform/"
      "backend/src/test/java/com/homecare/service/platform/"
      "backend/src/test/java/com/homecare/mapper/platform/"
      "backend/src/test/java/com/homecare/entity/platform/"
      "backend/src/test/java/com/homecare/domain/platform/"
      "backend/src/test/java/com/homecare/repository/platform/"
      "backend/src/test/java/com/homecare/spi/platform/"
      "backend/src/test/java/com/homecare/stub/platform/"
      "backend/src/main/java/com/homecare/auth/"
      "backend/src/main/java/com/homecare/common/"
      "backend/src/main/java/com/homecare/contract/"
      "backend/src/main/java/com/homecare/config/WebConfig.java"
      "backend/src/main/java/com/homecare/spi/HomeCareModuleDescriptor.java"
      "backend/src/main/java/com/homecare/spi/ModuleRegistry.java"
      "backend/src/main/java/com/homecare/HomeCareApplication.java"
      "backend/src/test/java/com/homecare/auth/"
      "backend/src/test/java/com/homecare/common/"
      "backend/src/test/java/com/homecare/contract/"
      "backend/pom.xml"
      "backend/src/main/resources/"
      "frontend/src/views/platform/"
      "frontend/src/api/"
      "frontend/src/components/"
      "frontend/src/registry/"
      "frontend/src/types/"
      "frontend/src/styles/"
      "frontend/src/mock/"
      "frontend/src/App.tsx"
      "frontend/src/main.tsx"
      "frontend/src/vite-env.d.ts"
      "frontend/package.json"
      "frontend/pnpm-lock.yaml"
      "frontend/pnpm-workspace.yaml"
      "frontend/vite.config.ts"
      "frontend/tsconfig.json"
      "frontend/index.html"
      "harness/tests/integration/platform/" "harness/tests/database/platform/"
    )
    ;;
  feat/m2-*|fix/m2-*|docs/m2-*)
    ROLE_LABEL="Member 2 (Dispatch & Time Window)"
    ALLOWED_PATTERNS=(
      "docs/business/dispatch.md"
      "harness/tasks/"
      "harness/evidence/"
      "harness/status.md"
      "docs/contracts/dispatch/"
      "backend/src/main/resources/db/dispatch/"
      "backend/src/main/java/com/homecare/config/dispatch/"
      "backend/src/main/java/com/homecare/controller/dispatch/"
      "backend/src/main/java/com/homecare/service/dispatch/"
      "backend/src/main/java/com/homecare/mapper/dispatch/"
      "backend/src/main/java/com/homecare/entity/dispatch/"
      "backend/src/main/java/com/homecare/domain/dispatch/"
      "backend/src/main/java/com/homecare/repository/dispatch/"
      "backend/src/main/java/com/homecare/spi/dispatch/"
      "backend/src/main/java/com/homecare/stub/dispatch/"
      "backend/src/test/java/com/homecare/config/dispatch/"
      "backend/src/test/java/com/homecare/controller/dispatch/"
      "backend/src/test/java/com/homecare/service/dispatch/"
      "backend/src/test/java/com/homecare/mapper/dispatch/"
      "backend/src/test/java/com/homecare/entity/dispatch/"
      "backend/src/test/java/com/homecare/domain/dispatch/"
      "backend/src/test/java/com/homecare/repository/dispatch/"
      "backend/src/test/java/com/homecare/spi/dispatch/"
      "backend/src/test/java/com/homecare/stub/dispatch/"
      "frontend/src/views/dispatch/"
      "harness/tests/integration/dispatch/" "harness/tests/database/dispatch/"
    )
    ;;
  feat/m3-*|fix/m3-*|docs/m3-*)
    ROLE_LABEL="Member 3 (Fulfillment & WorkOrder)"
    ALLOWED_PATTERNS=(
      "docs/business/fulfillment.md"
      "harness/tasks/"
      "harness/evidence/"
      "harness/status.md"
      "docs/contracts/fulfillment/"
      "backend/src/main/resources/db/fulfillment/"
      "backend/src/main/java/com/homecare/config/fulfillment/"
      "backend/src/main/java/com/homecare/controller/fulfillment/"
      "backend/src/main/java/com/homecare/service/fulfillment/"
      "backend/src/main/java/com/homecare/mapper/fulfillment/"
      "backend/src/main/java/com/homecare/entity/fulfillment/"
      "backend/src/main/java/com/homecare/domain/fulfillment/"
      "backend/src/main/java/com/homecare/repository/fulfillment/"
      "backend/src/main/java/com/homecare/spi/fulfillment/"
      "backend/src/main/java/com/homecare/stub/fulfillment/"
      "backend/src/test/java/com/homecare/config/fulfillment/"
      "backend/src/test/java/com/homecare/controller/fulfillment/"
      "backend/src/test/java/com/homecare/service/fulfillment/"
      "backend/src/test/java/com/homecare/mapper/fulfillment/"
      "backend/src/test/java/com/homecare/entity/fulfillment/"
      "backend/src/test/java/com/homecare/domain/fulfillment/"
      "backend/src/test/java/com/homecare/repository/fulfillment/"
      "backend/src/test/java/com/homecare/spi/fulfillment/"
      "backend/src/test/java/com/homecare/stub/fulfillment/"
      "frontend/src/views/fulfillment/"
      "harness/tests/integration/fulfillment/" "harness/tests/database/fulfillment/"
    )
    ;;
  feat/m4-*|fix/m4-*|docs/m4-*)
    ROLE_LABEL="Member 4 (Long-Term Contract)"
    ALLOWED_PATTERNS=(
      "docs/business/contract.md"
      "harness/tasks/"
      "harness/evidence/"
      "harness/status.md"
      "docs/contracts/agreement/"
      "backend/src/main/resources/db/agreement/"
      "backend/src/main/java/com/homecare/config/agreement/"
      "backend/src/main/java/com/homecare/controller/agreement/"
      "backend/src/main/java/com/homecare/service/agreement/"
      "backend/src/main/java/com/homecare/mapper/agreement/"
      "backend/src/main/java/com/homecare/entity/agreement/"
      "backend/src/main/java/com/homecare/domain/agreement/"
      "backend/src/main/java/com/homecare/repository/agreement/"
      "backend/src/main/java/com/homecare/spi/agreement/"
      "backend/src/main/java/com/homecare/stub/agreement/"
      "backend/src/test/java/com/homecare/config/agreement/"
      "backend/src/test/java/com/homecare/controller/agreement/"
      "backend/src/test/java/com/homecare/service/agreement/"
      "backend/src/test/java/com/homecare/mapper/agreement/"
      "backend/src/test/java/com/homecare/entity/agreement/"
      "backend/src/test/java/com/homecare/domain/agreement/"
      "backend/src/test/java/com/homecare/repository/agreement/"
      "backend/src/test/java/com/homecare/spi/agreement/"
      "backend/src/test/java/com/homecare/stub/agreement/"
      "frontend/src/views/agreement/"
      "harness/tests/integration/agreement/" "harness/tests/database/agreement/"
    )
    ;;
  fix/integration-repository-layout)
    ROLE_LABEL="Approved repository layout migration"
    ALLOWED_PATTERNS=(
      "database/" "contracts/" "tests/" "scripts/" "docs/" "archive/" "harness/"
      "frontend/src/App.tsx"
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
  fix/integration-physical-unification)
    ROLE_LABEL="Authorized physical architecture migration"
    ALLOWED_PATTERNS=("backend/" "frontend/" "harness/tests/" "harness/" "harness/scripts/" "docs/" "docs/contracts/" ".agents/skills/" "README.md" "AGENTS.md")
    ;;
  feat/integration-*|fix/integration-*)
    ROLE_LABEL="Authorized cross-module integration task"
    ALLOWED_PATTERNS=(
      "backend/" "frontend/" "backend/src/main/resources/db/" "harness/tests/" "docs/contracts/"
      "docs/business/" "docs/flows.md" "harness/tasks/" "harness/evidence/" "harness/status.md"
      "report/chapters/"
    )
    ;;
  contract/align-*)
    ROLE_LABEL="Cross-Module Contract & ADR Alignment"
    ALLOWED_PATTERNS=(
      "docs/contracts/"
      "docs/"
      "harness/"
      "report/"
      "archive/"
      "harness/tests/e2e/"
      "backend/src/main/resources/db/platform/README.md"
      "backend/src/main/resources/db/dispatch/README.md"
      "backend/src/main/resources/db/fulfillment/README.md"
      "backend/src/main/resources/db/agreement/README.md"
      "docs/git-branch-handbook.md"
      "docs/critical-path.md"
      "README.md"
      "AGENTS.md"
      ".agents/skills/home-care-merge/SKILL.md"
      ".agents/skills/home-care-merge/agents/openai.yaml"
      ".agents/skills/home-care-merge/scripts/inventory.py"
      ".agents/skills/home-care-report/"
      ".agents/skills/home-care-acceptance/"
      ".gitignore"
      "harness/scripts/"
      "docker-compose.yml"
      "docker-compose.yaml"
    )
    ;;
  release/*)
    ROLE_LABEL="Release & Integration Assembly"
    ALLOWED_PATTERNS=(
      "harness/evidence/"
      "harness/tasks/"
      "harness/status.md"
      "harness/tests/e2e/"
      "harness/scripts/"
    )
    ;;
  *)
    echo "[FAIL] Unrecognized branch naming: '$BRANCH'." >&2
    echo "       Expected: feat/m{1..4}-*, fix/m{1..4}-*, docs/m{1..4}-*, contract/align-*, or release/*." >&2
    exit 1
    ;;
esac

# Collect changed files: commits ahead of base + staged + unstaged + untracked
TMP_LIST="$(mktemp)"
trap 'rm -f "$TMP_LIST"' EXIT

if ! git merge-base "$BASE_BRANCH" HEAD >/dev/null; then
  echo "[FAIL] Branch has no common ancestor with '$BASE_BRANCH'." >&2
  exit 1
fi
git -c core.quotePath=false diff --name-only --no-renames "${BASE_BRANCH}...HEAD" >> "$TMP_LIST"
git -c core.quotePath=false diff --name-only --no-renames --cached >> "$TMP_LIST"
git -c core.quotePath=false diff --name-only --no-renames >> "$TMP_LIST"
git -c core.quotePath=false ls-files --others --exclude-standard >> "$TMP_LIST"

CHANGED_FILES="$(sort -u "$TMP_LIST" | sed '/^$/d')"

if [[ -z "$CHANGED_FILES" ]]; then
  echo "[PASS] Branch '$BRANCH' ($ROLE_LABEL): no changed files detected."
  exit 0
fi

VIOLATIONS=()
while IFS= read -r file; do
  matched=0
  for pat in "${ALLOWED_PATTERNS[@]}"; do
    if [[ "$pat" == */ ]]; then
      if [[ "$file" == "$pat"* ]]; then
        matched=1
        break
      fi
    else
      if [[ "$file" == "$pat" ]]; then
        matched=1
        break
      fi
    fi
  done
  if [[ "$matched" -eq 0 ]]; then
    VIOLATIONS+=("$file")
  fi
done <<< "$CHANGED_FILES"

if [[ "${#VIOLATIONS[@]}" -gt 0 ]]; then
  echo "[FAIL] Ownership violation detected on branch '$BRANCH' ($ROLE_LABEL):" >&2
  for v in "${VIOLATIONS[@]}"; do
    echo "  - $v" >&2
  done
  echo "" >&2
  echo "Allowed paths for this branch:" >&2
  for pat in "${ALLOWED_PATTERNS[@]}"; do
    echo "  * $pat" >&2
  done
  echo "" >&2
  echo "Remediation: revert out-of-bounds files (e.g., git checkout ${BASE_BRANCH:-main} -- <file>) or use a contract/align-* branch after team alignment." >&2
  exit 1
fi

COUNT="$(printf '%s\n' "$CHANGED_FILES" | wc -l | tr -d ' ')"
echo "[PASS] Branch '$BRANCH' ($ROLE_LABEL): all $COUNT changed file(s) are within allowed ownership boundaries."
exit 0
