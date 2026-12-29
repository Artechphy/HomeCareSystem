"""创建、检查或索引 home-care 的报告记录。只依赖 Python 3 标准库。"""
import argparse
from datetime import datetime
from pathlib import Path
import re
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
REPORT = ROOT / "docs/report"
MODULES = {"m1": "m1-platform", "m2": "m2-dispatch", "m3": "m3-fulfillment",
           "m4": "m4-contract", "shared": "shared"}
SECTIONS = "实验一 实验二 实验三 实验四 1 2 3 4 5 6 7 8 9".split()
FIELDS = "开始 分工与计划 报告位置 需求与设计 环境 实现定位 实际进度 结果分析与讨论 报告素材".split()
RUN = "场景与版本 步骤与预期 实际与证据 结果".split()


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def create(task, title):
    branch = git("branch", "--show-current")
    match = re.fullmatch(r"(?:feat|fix)/(m[1-4])-.+", branch)
    if match:
        scope = match[1]
    elif re.fullmatch("release/.+", branch):
        scope = "shared"
    else:
        raise SystemExit("此分支不允许新建报告分片记录。请核对分支手册。")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}", task) or not title.strip():
        raise SystemExit("需要 ASCII 任务号（字母、数字、短横线或下划线）和标题。")
    if scope != "shared" and re.match(r"m[1-4]-", task.lower()) and task[:2].lower() != scope:
        raise SystemExit("任务号与分支模块不匹配。")
    now = datetime.now().astimezone()
    path = REPORT / MODULES[scope] / "worklog" / (now.strftime("%Y%m%d-") + task) / "record.md"
    if path.resolve() != path:
        raise SystemExit("记录路径含符号链接，请核实目录。")
    if path.exists():
        raise SystemExit(f"记录已存在，请续写 {path.relative_to(ROOT)}")
    values = {"TASK": task, "TITLE": title, "BRANCH": branch,
              "TIME": now.isoformat(timespec="seconds"), "HEAD": git("rev-parse", "--short", "HEAD"),
              "STATE": "（起点有工作区改动）" if git("status", "--porcelain") else "（起点干净）"}
    template = (HERE / "record-template.md").read_text(encoding="utf-8")
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8") as output:
        output.write(re.sub(r"@([A-Z]+)@", lambda m: values[m[1]], template))
    print(path.relative_to(ROOT))


def field(body, key):
    m = re.search(r"^- " + key + r"：(.*)$", body, re.M)
    return m[1].strip() if m else ""


def inspect_record(path):
    body = path.read_text(encoding="utf-8")
    errors = []
    title = body.partition("\n")[0]
    if not title.startswith("# ") or not title[2:].strip():
        errors.append("缺少任务标题")
    if "{{" in body or re.search(r"@[A-Z]+@", body):
        errors.append("有未替换占位")
    errors.extend("缺少" + k for k in FIELDS if not field(body, k))
    if not re.search(r"^## 过程与取舍\n\s*(?!- 实现定位：)\S", body, re.M):
        errors.append("缺少过程与取舍")
    sections = field(body, "报告位置").split()
    if set(sections) - set(SECTIONS):
        errors.append("报告位置请用空格分隔，限实验一至实验四和数字 1 至 9")
    runs = re.split(r"^### +", body.partition("## 验证\n")[2].partition("## 交接\n")[0], flags=re.M)[1:]
    if not runs:
        errors.append("缺少验证块或标题")
    for i, run in enumerate(runs, 1):
        errors.extend(f"第{i}轮缺少{k}" for k in RUN if not field(run, k))
        if field(run, "结果") not in ("通过", "失败", "阻塞", "未验证"):
            errors.append(f"第{i}轮结果无效")
    prefix = path.relative_to(REPORT).parts[0].split("-")[0] + "_fig_"
    for url in re.findall(r"\]\(([^)\n]*)\)", body):
        if url.startswith(("https://", "http://", "#")):
            continue
        link = Path(url.split("#")[0])
        target = (path.parent / link).resolve()
        if link.is_absolute() or ROOT not in target.parents or not target.is_file():
            errors.append("无效仓库附件 " + url)
        if link.suffix.lower() in (".png", ".jpg", ".jpeg", ".webp", ".svg", ".gif") and not link.name.startswith(prefix):
            errors.append("图片应以 " + prefix + " 开头")
    results = " → ".join(field(run, "结果") for run in runs)
    return sections, errors, f"{title[2:]}（按记录顺序：{results}）"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    new = sub.add_parser("new", help="按分支建记录")
    new.add_argument("task")
    new.add_argument("title")
    sub.add_parser("check", help="检查一份或多份记录").add_argument("files", type=Path, nargs="+")
    sub.add_parser("index", help="按章节列出当前工作树中的记录")
    args = parser.parse_args()
    if args.action == "new":
        return create(args.task, args.title)
    if args.action == "check":
        failed = False
        for file in args.files:
            path = file.resolve()
            if not path.is_file() or REPORT not in path.parents:
                raise SystemExit(f"找不到报告目录内的记录 {file}")
            _, errors, _ = inspect_record(path)
            print(file, "、".join(errors) if errors else "格式检查通过")
            failed |= bool(errors)
        raise SystemExit(int(failed))
    index = {s: [] for s in SECTIONS}
    index["待修订"] = []
    for module in MODULES.values():
        for path in sorted((REPORT / module / "worklog").glob("*/record.md")):
            sections, errors, summary = inspect_record(path)
            detail = "、".join(errors) if errors else summary
            for section in (["待修订"] if errors else set(sections)):
                index[section].append(f"{detail} · {path.relative_to(ROOT)}")
    for section, records in index.items():
        print("##", "项目第" + section + "章" if section.isdigit() else section)
        print("\n".join("- " + r for r in records) or "（无记录）")


if __name__ == "__main__":
    main()
