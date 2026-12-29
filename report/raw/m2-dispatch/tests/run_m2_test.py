#!/usr/bin/env python3
# -*- coding: utf-8 -*-
r"""M2 模块独立验收脚本（自包含）。

用法：python run_m2_test.py
测试文件位于 report/m2-dispatch/tests/，需定位 HomeCareSystem 仓库根读取源码：
  - 优先用环境变量 HOME_CARE_REPO 指向仓库根；
  - 否则用默认位置 D:\javawork_qimo\HomeCareSystem。
自动探测 JDK(>=21)，编译契约+替身+M2源码+验证程序，运行 T01–T11，
把 UTF-8 日志写到本目录下的 compile_output.txt / run_output.txt。
"""
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
# 测试文件已从仓库移到 report 目录，需显式定位仓库根。
# 优先级：环境变量 HOME_CARE_REPO > 常见默认位置 > 旧的内嵌相对位置（若仍在仓库内）。
DEFAULT_REPO = Path(r"D:\javawork_qimo\new_HomeCareSystem")


def find_repo():
    candidates = []
    env = os.environ.get("HOME_CARE_REPO", "").strip()
    if env:
        candidates.append(Path(env))
    candidates.append(DEFAULT_REPO)
    candidates.append(HERE.parents[1])  # 兼容旧位置：仓库/tests/m2_dispatch
    for c in candidates:
        if c and (c / "contracts" / "shared" / "development-kit").is_dir():
            return c.resolve()
    raise RuntimeError(
        "未找到 HomeCareSystem 仓库根，请设置环境变量 HOME_CARE_REPO 指向仓库目录"
    )


ROOT = find_repo()
KIT = ROOT / "contracts" / "shared" / "development-kit"
M2SRC = ROOT / "backend" / "modules" / "m2_dispatch" / "src" / "main" / "java"
VERIFY = HERE / "M2Verification.java"


def _jdk_version(javac):
    """从 `javac -version` 解析主版本号，如 'javac 25.0.1' -> 25。"""
    try:
        r = subprocess.run([javac, "-version"], capture_output=True, text=True, timeout=10)
        m = re.search(r"(\d+)", (r.stdout or "") + (r.stderr or ""))
        return int(m.group(1)) if m else 0
    except Exception:
        return 0


def find_jdk():
    """探测 JDK >= 21：JAVA_HOME -> PATH -> 常见安装根目录（按版本从高到低）。

    不写死任何本机绝对路径或具体版本，换机器/换用户均可运行。
    """
    seen = set()
    candidates = []

    home = os.environ.get("JAVA_HOME", "")
    if home:
        candidates.append(os.path.join(home, "bin"))

    jc_path = shutil.which("javac")
    if jc_path:
        candidates.append(os.path.dirname(jc_path))

    # 跨平台扫描常见安装根目录，不绑定特定用户或盘符
    roots = [r"C:\Program Files\Java", r"C:\Program Files\Eclipse Adoptium",
             "/usr/lib/jvm", os.path.expanduser("~/.sdkman/candidates/java")]
    for root in roots:
        candidates += glob.glob(os.path.join(root, "jdk*", "bin"))
        candidates += glob.glob(os.path.join(root, "jdk*.*", "bin"))

    best = None
    best_ver = 0
    for d in candidates:
        norm = os.path.normcase(os.path.abspath(d))
        if norm in seen or not os.path.isdir(d):
            continue
        seen.add(norm)
        jc, jv = os.path.join(d, "javac.exe"), os.path.join(d, "java.exe")
        if not (os.path.isfile(jc) and os.path.isfile(jv)):
            jc, jv = os.path.join(d, "javac"), os.path.join(d, "java")
        if not (os.path.isfile(jc) and os.path.isfile(jv)):
            continue
        ver = _jdk_version(jc)
        if ver >= 21 and ver > best_ver:
            best, best_ver = (jc, jv), ver

    if best:
        return best
    raise RuntimeError("未找到 JDK 21+ 的 javac/java，请设置 JAVA_HOME 或安装 JDK 21+ 后加入 PATH")


def main():
    javac, java = find_jdk()
    out = tempfile.mkdtemp(prefix="m2_verify_")
    try:
        srcs = []
        srcs += glob.glob(str(KIT / "java" / "*.java"))
        srcs += glob.glob(str(KIT / "mocks" / "reference" / "*" / "*.java"))
        srcs += glob.glob(str(KIT / "mocks" / "java" / "*.java"))
        # 领域回归：仅编译不依赖 Spring 的领域内核（domain + 5 个 service + 纯 Java 仓储）。
        # entity/mapper/config/web/stub/scheduler 与 JDBC 仓储属装配层，由 mvn compile 覆盖。
        srcs += glob.glob(str(M2SRC / "com" / "homecare" / "m2" / "domain" / "*.java"))
        for name in ("TimeResourceService", "CandidateRanker", "DispatchService",
                     "QuoteService", "OnceBillingService"):
            srcs.append(str(M2SRC / "com" / "homecare" / "m2" / "service" / (name + ".java")))
        for name in ("TimeResourceStore", "DispatchStore", "BillingStore",
                     "InMemoryTimeResourceStore", "InMemoryDispatchStore", "InMemoryBillingStore"):
            srcs.append(str(M2SRC / "com" / "homecare" / "m2" / "store" / (name + ".java")))
        srcs += [str(VERIFY)]

        args = [javac, "--release", "21", "-encoding", "UTF-8", "-d", out] + srcs
        comp = subprocess.run(args, capture_output=True, text=True,
                              encoding="utf-8", errors="replace")
        (HERE / "compile_output.txt").write_text(
            "COMPILE_EXIT=%d\n--- STDOUT ---\n%s\n--- STDERR ---\n%s\n"
            % (comp.returncode, comp.stdout, comp.stderr), encoding="utf-8")
        print("COMPILE_EXIT=%d" % comp.returncode)
        if comp.returncode != 0:
            print(comp.stderr)
            return comp.returncode

        run = subprocess.run(
            [java, "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
             "-ea", "-cp", out, "M2Verification"],
            capture_output=True, text=True, encoding="utf-8", errors="replace")
        (HERE / "run_output.txt").write_text(
            "RUN_EXIT=%d\n%s\n--- STDERR ---\n%s\n" % (run.returncode, run.stdout, run.stderr),
            encoding="utf-8")
        print("RUN_EXIT=%d" % run.returncode)
        print(run.stdout)
        return run.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
