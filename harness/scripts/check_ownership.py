"""Exercise ownership policy in a disposable synthetic Git repo."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
checker = root / "scripts/check-ownership.sh"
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
    core = repo / "backend/core/fixture.java"
    core.parent.mkdir(parents=True)
    core.write_text("fixture\n")
    git("add", ".")
    git("commit", "-m", "baseline")
    git("update-ref", "refs/remotes/origin/main", "HEAD")
    git("branch", "develop")
    check(False, "protected main")
    git("switch", "-c", "fix/m2-fixture")
    legal = repo / "report/chapters/m2-dispatch/中文记录.md"
    legal.parent.mkdir(parents=True)
    legal.write_text("fixture\n")
    check(True, "own module Chinese report")
    illegal = repo / "backend/core/other.java"
    illegal.write_text("fixture\n")
    check(False, "cross-module source")
    illegal.unlink()
    legal.unlink()
    target = repo / "backend/modules/m2_dispatch/fixture.java"
    target.parent.mkdir(parents=True)
    git("mv", str(core.relative_to(repo)), str(target.relative_to(repo)))
    check(False, "rename across ownership boundary")
    git("reset", "--hard", "HEAD")  # only synthetic repo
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
