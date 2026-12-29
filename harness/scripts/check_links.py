"""Check filesystem links in project documentation and archived Markdown."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[2]
files = [root / "README.md", root / "AGENTS.md", root / "report/requirements.md", root / "archive/README.md"]
for directory in ("docs", "backend/src/main/resources/db", ".agents", "harness", "archive"):
    files.extend(p for p in (root / directory).rglob("*.md")
                 if not any(part in (".runtime", "runs") for part in p.parts)
                 and not p.is_relative_to(root / "docs/design/style"))
report = root / "report"
files.extend(report.glob("*.md"))
for folder in ("templates", "chapters", "assets"):
    files.extend((report / folder).rglob("*.md"))
errors = []
for page in sorted(set(files)):
    for href in re.findall(r"\]\(([^)]+)\)", page.read_text()):
        if "://" in href or href.startswith("#") or href.startswith("mailto:"):
            continue
        if not (page.parent / href.split("#")[0]).exists():
            errors.append(f"{page.relative_to(root)}: {href}")
registry = report / "assets/figure-table-registry.md"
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
print(f"{len(set(files))} documents checked, {len(errors)} issues")
sys.exit(bool(errors))
