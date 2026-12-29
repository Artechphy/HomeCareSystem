"""Exercise ownership policy in a disposable synthetic Git repo."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
checker = root / "harness/scripts/check-ownership.sh"
with tempfile.TemporaryDirectory(prefix="home-care-ownership-") as directory:
    repo = Path(directory)

    def git(*args):
        return subprocess.check_output(["git", *args], cwd=repo, text=True, stderr=subprocess.STDOUT).strip()

    def check(expected, label):
        result = subprocess.run(["bash", str(checker)], cwd=repo, text=True, capture_output=True)
        if (result.returncode == 0) != expected:
            raise AssertionError(f"{label} unexpected exit {result.returncode}: {result.stdout}{result.stderr}")
        print(f"PASS {label} exit={result.returncode}")

    git("init", "-b", "main")
    git("config", "user.name", "Harness fixture")
    git("config", "user.email", "fixture@example.invalid")
    core = repo / "backend/src/main/java/com/homecare/config/fixture.java"
    core.parent.mkdir(parents=True)
    core.write_text("fixture\n")
    git("add", ".")
    git("commit", "-m", "baseline")
    git("update-ref", "refs/remotes/origin/main", "HEAD")
    git("branch", "develop")
    check(False, "protected main")
    git("switch", "-c", "fix/m2-fixture")
    legal = repo / "harness/evidence/m2-dispatch/中文记录.md"
    legal.parent.mkdir(parents=True)
    legal.write_text("fixture\n")
    check(True, "module Chinese evidence")
    for path, allowed in (
        ("backend/src/main/resources/db/dispatch/01_schema.sql", True),
        ("backend/src/main/resources/db/agreement/01_schema.sql", False),
        ("harness/tests/database/dispatch/03_verify_constraints.sql", True),
        ("harness/tests/database/platform/03_verify_constraints.sql", False),
        ("harness/tests/integration/dispatch/Test.java", True),
        ("docs/contracts/dispatch/notes.md", True),
        ("docs/contracts/platform/notes.md", False),
        ("database/m2_dispatch/01_schema.sql", False),
    ):
        probe = repo / path
        probe.parent.mkdir(parents=True, exist_ok=True)
        probe.write_text("fixture\n")
        check(allowed, path)
        probe.unlink()
    illegal = repo / "backend/src/main/java/com/homecare/config/other.java"
    illegal.write_text("fixture\n")
    check(False, "cross-module source")
    illegal.unlink()
    legal.unlink()
    obsolete = repo / "report/chapters/m2-dispatch/中文记录.md"
    obsolete.parent.mkdir(parents=True)
    obsolete.write_text("fixture")
    check(False, "obsolete chapter directory")
    obsolete.unlink()
    target = repo / "backend/src/main/java/com/homecare/service/dispatch/fixture.java"
    target.parent.mkdir(parents=True)
    git("mv", str(core.relative_to(repo)), str(target.relative_to(repo)))
    check(False, "rename across ownership boundary")
    git("reset", "--hard", "HEAD")  # only synthetic repo
    git("switch", "-c", "fix/m1-fixture")
    platform = repo / "backend/src/main/java/com/homecare/service/platform/Own.java"
    platform.parent.mkdir(parents=True)
    platform.write_text("fixture\n")
    check(True, "platform own service")
    foreign = repo / "backend/src/main/java/com/homecare/config/dispatch/Other.java"
    foreign.parent.mkdir(parents=True)
    foreign.write_text("fixture\n")
    check(False, "platform cannot edit dispatch configuration")
    foreign.unlink()
    platform.unlink()
    foreign_ui = repo / "frontend/src/views/fulfillment/Other.tsx"
    foreign_ui.parent.mkdir(parents=True)
    foreign_ui.write_text("fixture\n")
    check(False, "platform cannot edit fulfillment view")
    foreign_ui.unlink()
    git("switch", "-c", "contract/align-fixture")
    path = repo / "harness/tasks/fixture.md"
    path.parent.mkdir(parents=True)
    path.write_text("fixture\n")
    check(True, "authorized harness path")
    illegal.write_text("fixture\n")
    check(False, "alignment cannot edit business code")
    illegal.unlink()
    path.unlink()
    git("switch", "-c", "fix/integration-fixture")
    illegal.write_text("fixture\n")
    check(True, "authorized integration business path")
    rogue = repo / "secret.txt"
    rogue.write_text("fixture\n")
    check(False, "integration cannot change arbitrary file")
    illegal.unlink()
    rogue.unlink()
    git("switch", "--orphan", "fix/m2-unrelated")
    git("commit", "--allow-empty", "-m", "unrelated")
    check(False, "unrelated history")
