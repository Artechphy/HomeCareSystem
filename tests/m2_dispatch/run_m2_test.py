#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""M2 模块独立验收脚本（自包含）。

用法：python tests/m2_dispatch/run_m2_test.py
自动定位仓库根、探测 JDK(>=21)，编译契约+替身+M2源码+验证程序，运行 T01–T11，
把 UTF-8 日志写到本目录下的 compile_output.txt / run_output.txt。
"""
import glob
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]              # tests/m2_dispatch -> tests -> 仓库根
KIT = ROOT / "contracts" / "shared" / "development-kit"
M2SRC = ROOT / "backend" / "modules" / "m2_dispatch" / "src" / "main" / "java"
VERIFY = HERE / "M2Verification.java"


def find_jdk():
    """优先本机已知 JDK 25/21，再回退 PATH。"""
    candidates = [
        r"C:\Program Files\Java\jdk-25\bin",
        r"C:\Program Files\Java\jdk-21\bin",
        r"C:\Program Files\Eclipse Adoptium\jdk-21\bin",
    ]
    for d in candidates:
        jc, jv = os.path.join(d, "javac.exe"), os.path.join(d, "java.exe")
        if os.path.isfile(jc) and os.path.isfile(jv):
            return jc, jv
    jc, jv = shutil.which("javac"), shutil.which("java")
    if jc and jv:
        return jc, jv
    raise RuntimeError("未找到 JDK 21+ 的 javac/java，请安装或加入 PATH")


def main():
    javac, java = find_jdk()
    out = tempfile.mkdtemp(prefix="m2_verify_")
    try:
        srcs = []
        srcs += glob.glob(str(KIT / "java" / "*.java"))
        srcs += glob.glob(str(KIT / "mocks" / "reference" / "*" / "*.java"))
        srcs += glob.glob(str(KIT / "mocks" / "java" / "*.java"))
        srcs += glob.glob(str(M2SRC / "**" / "*.java"), recursive=True)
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
