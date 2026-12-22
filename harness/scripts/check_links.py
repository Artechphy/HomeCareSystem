"""Check filesystem links in active documentation, excluding historical snapshots."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[2]
files = [root / "README.md", root / "AGENTS.md", root / "report/requirements.md", root / "archive/README.md"]
for directory in ("docs", "contracts", "database", ".agent", ".agents", "harness"):
    files.extend(p for p in (root / directory).rglob("*.md")
                 if not any(part in (".runtime", "runs") for part in p.parts))
errors = []
for page in sorted(set(files)):
    for href in re.findall(r"\]\(([^)]+)\)", page.read_text()):
        if "://" in href or href.startswith("#") or href.startswith("mailto:"):
            continue
        if not (page.parent / href.split("#")[0]).exists():
            errors.append(f"{page.relative_to(root)}: {href}")
for error in errors:
    print(error)
print(f"{len(set(files))} active documents checked, {len(errors)} missing paths")
sys.exit(bool(errors))
