"""Inspect fetched origin refs. Never fetch, checkout, or modify the repository."""
import json
import subprocess
import sys

BRANCHES = ("main", "develop", "feat/m1-platform", "feat/m2-dispatch",
            "feat/m3-fulfillment", "feat/m4-contract")


def git(*args, optional=False):
    result = subprocess.run(["git", *args], stdout=subprocess.PIPE, text=True)
    if optional and result.returncode == 1:
        return None
    result.check_returncode()
    return result.stdout.rstrip("\n")


def inventory():
    if git("rev-parse", "--is-shallow-repository") != "false":
        sys.exit("浅仓库不能判断断史。请使用完整隔离副本。")
    heads = {b: git("rev-parse", "--verify", "refs/remotes/origin/" + b + "^{commit}")
             for b in BRANCHES}
    base = heads["develop"]
    result = {"origin_cache": heads, "relative_to_develop": {}}
    for branch, tip in heads.items():
        if branch == "develop":
            continue
        common = git("merge-base", "--all", base, tip, optional=True)
        row = {"merge_bases": common.splitlines() if common else []}
        result["relative_to_develop"][branch] = row
        if not common:
            row["state"] = "unrelated"
        elif tip == base:
            row["state"] = "same"
        elif common == tip:
            row["state"] = "contained"
        elif common == base:
            row["state"] = "ahead"
        else:
            row["state"] = "diverged"
        if not branch.startswith("feat/") or row["state"] in ("same", "contained"):
            continue
        module = branch.split("/")[1]
        folder = module.replace("-", "_")
        allowed = [f"contracts/{module}/", f"docs/report/{module}/",
                   f"database/{folder}/", f"tests/{folder}/",
                   f"backend/modules/{folder}/", f"frontend/modules/{folder}/"]
        if module.startswith("m1-"):
            allowed.extend(["backend/core/", "frontend/shell/"])
        start = common if common and "\n" not in common else base
        row["diff_from"] = start
        changes = git("diff", "--no-renames", "--name-status", "-z", start, tip).split("\0")
        row["module_changes"] = []
        row["review_separately"] = []
        for status, path in zip(changes[::2], changes[1::2]):
            key = "module_changes" if path.startswith(tuple(allowed)) else "review_separately"
            row[key].append([status, path])
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        inventory()
    except subprocess.CalledProcessError:
        sys.exit("Git 读取失败。核对仓库及 origin 六个引用，不能将缺失引用当成空分支。")
