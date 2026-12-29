"""Check filesystem links in active documentation, excluding historical snapshots."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[2]
files = [root / "README.md", root / "AGENTS.md", root / "report/requirements.md", root / "archive/README.md"]
for directory in ("docs", "contracts", "database", ".agent", ".agents", "harness"):
    files.extend(p for p in (root / directory).rglob("*.md")
                 if not any(part in (".runtime", "runs") for part in p.parts))
report = root / "report"
files.extend(report.glob("*.md"))
for folder in ("00-control", "chapters", "assets"):
    files.extend((report / folder).rglob("*.md"))
# Historical logs retain their original relative screenshot references.
files.extend((report / "raw/m4-contract/worklog").rglob("record.md"))
errors = []
for page in sorted(set(files)):
    for href in re.findall(r"\]\(([^)]+)\)", page.read_text()):
        if "://" in href or href.startswith("#") or href.startswith("mailto:"):
            continue
        if not (page.parent / href.split("#")[0]).exists():
            errors.append(f"{page.relative_to(root)}: {href}")
registry = report / "00-control/figure-table-registry.md"
assets = report / "assets"
registered = set()
for entry in re.findall(r"`(?:assets/)?((?:diagrams-src|diagrams-img|screenshots)/[^`]+)`", registry.read_text()):
    registered.add(entry)
    if not (assets / entry).is_file():
        errors.append(f"Missing registered asset: {entry}")
for folder in ("diagrams-src", "diagrams-img", "screenshots"):
    for item in (assets / folder).glob("fig-*"):
        if item.relative_to(assets).as_posix() not in registered:
            errors.append(f"Unregistered asset: {item.name}")
print(f"{len(registered)} registered assets checked")
for error in errors:
    print(error)
print(f"{len(set(files))} active documents checked, {len(errors)} issues")
sys.exit(bool(errors))
