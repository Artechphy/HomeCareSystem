"""Home-Care local Harness. Uses only a worktree-owned container and processes."""
import argparse
import contextlib
import datetime as dt
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import signal
import socket
import subprocess
import sys
import time
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[2]
RUNTIME = ROOT / "harness/.runtime"
STATE = RUNTIME / "state.json"
OWNER = hashlib.sha256(str(ROOT).encode()).hexdigest()[:16]
CONTAINER = f"home-care-harness-{OWNER}"
USER = "hc_harness"
MODULES = ("platform", "dispatch", "fulfillment", "agreement")
SCENARIOS = tuple(f"E{i}" for i in range(1, 8))
SHELL = ROOT / "frontend"


class Blocked(Exception):
    pass


class Failed(Exception):
    pass


def output(command, *, env=None, cwd=ROOT, timeout=30, check=True):
    proc = subprocess.run(command, cwd=cwd, env=env, text=True,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
    if check and proc.returncode:
        raise Blocked(f"{command[0]} failed (exit {proc.returncode}): {proc.stdout.strip()[:800]}")
    return proc


def read_state():
    if not STATE.exists():
        return {}
    return json.loads(STATE.read_text())


def save_state(state):
    temp = STATE.with_suffix(".tmp")
    fd = os.open(temp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as stream:
        json.dump(state, stream, indent=2)
    temp.replace(STATE)


def java_env():
    env = os.environ.copy()
    paths = [env.get("JAVA_HOME"), "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"]
    if sys.platform == "darwin":
        found = output(["/usr/libexec/java_home", "-v", "21"], check=False)
        if found.returncode == 0:
            paths.append(found.stdout.strip())
    for home in paths:
        if home and (Path(home) / "bin/javac").exists():
            env["JAVA_HOME"] = home
            env["PATH"] = f"{home}/bin:{env.get('PATH', '')}"
            if re.search(r"javac 21(?:\D|$)", output(["javac", "-version"], env=env).stdout):
                return env
    if shutil.which("javac") and re.search(r"javac 21(?:\D|$)", output(["javac", "-version"]).stdout):
        env.pop("JAVA_HOME", None)
        return env
    raise Blocked("JDK 21 is required; set JAVA_HOME to a JDK 21 installation.")


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def docker_available():
    if not shutil.which("docker"):
        raise Blocked("Docker CLI missing; install/start the existing Docker runtime.")
    if output(["docker", "info", "--format", "{{.ServerVersion}}"], check=False).returncode:
        raise Blocked("Docker daemon is unavailable; start Docker and retry.")


def own_container(state):
    ident = state.get("container")
    if not ident:
        return None
    result = output(["docker", "inspect", ident], check=False)
    if result.returncode:
        return None
    info = json.loads(result.stdout)[0]
    if (info["Id"] != ident or info["Name"] != "/" + CONTAINER or
            info["Config"]["Labels"].get("home-care.harness.owner") != OWNER):
        raise Blocked("Container identity or owner mismatch; refusing to operate.")
    return info


def ensure_db(state):
    docker_available()
    info = own_container(state)
    if info and not info["State"]["Running"]:
        output(["docker", "start", state["container"]])
    if not info:
        if output(["docker", "inspect", CONTAINER], check=False).returncode == 0:
            raise Blocked(f"Existing container {CONTAINER} lacks matching saved ownership; inspect it manually.")
        password = secrets.token_hex(24)
        env = os.environ.copy()
        env.update(POSTGRES_USER=USER, POSTGRES_PASSWORD=password, POSTGRES_DB="hcmerge")
        ident = output(["docker", "run", "-d", "--name", CONTAINER,
                        "--label", f"home-care.harness.owner={OWNER}", "-p", "127.0.0.1::5432",
                        "--env", "POSTGRES_USER", "--env", "POSTGRES_PASSWORD", "--env", "POSTGRES_DB",
                        "postgres:16-alpine"], env=env, timeout=180).stdout.strip()
        state.update(container=ident, password=password, seeded=False)
        save_state(state)
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        own_container(state)
        ready = output(["docker", "exec", state["container"], "pg_isready", "-h", "127.0.0.1", "-U", USER, "-d", "hcmerge"],
                       check=False)
        if ready.returncode == 0:
            probe = output(["docker", "exec", state["container"], "psql", "-h", "127.0.0.1", "-U", USER, "-d", "hcmerge",
                            "-At", "-c", "SELECT 1;"], check=False)
            if probe.returncode == 0 and probe.stdout.strip() == "1":
                break
        time.sleep(0.5)
    else:
        raise Blocked("Owned PG16 container did not become ready.")
    info = own_container(state)
    state["pg_port"] = int(info["NetworkSettings"]["Ports"]["5432/tcp"][0]["HostPort"])
    save_state(state)
    version = sql(state, "hcmerge", "show server_version_num;").strip()
    if not version.startswith("16"):
        raise Blocked("Owned database is not PostgreSQL 16.")
    print(f"PG16 ready at 127.0.0.1:{state['pg_port']} (owned container)")


def sql(state, database, statement):
    own_container(state)
    return output(["docker", "exec", state["container"], "psql", "-U", USER, "-d", database,
                   "-At", "-v", "ON_ERROR_STOP=1", "-c", statement]).stdout


def schema_files():
    for module in MODULES:
        schema = ROOT / "backend/src/main/resources/db" / module / "01_schema.sql"
        seed = schema.with_name("02_seed.sql")
        if not schema.exists() or not seed.exists():
            raise Blocked(f"Incomplete schema/seed pair for {module}")
        yield schema
        yield seed


def export_sql():
    # Use the same sources and order as the isolated application startup.
    target = ROOT / "report/dist/home-care-database-four-modules.sql"
    target.parent.mkdir(parents=True, exist_ok=True)
    chunks = []
    for path in schema_files():
        chunks.append(f"-- {path.parent.name}/{path.name}\n".encode() + path.read_bytes() + b"\n")
    temporary = target.with_suffix(".sql.tmp")
    temporary.write_bytes(b"\n".join(chunks))
    temporary.replace(target)
    print(f"Exported {target.relative_to(ROOT)}")
    return target


def import_seed(state, database, *, actors_only=False, bundle=None):
    own_container(state)
    for path in ([bundle] if bundle else schema_files()):
        if actors_only and path.name == "02_seed.sql" and path.parent.name != "platform":
            continue
        with path.open("rb") as source:
            result = subprocess.run(["docker", "exec", "-i", state["container"], "psql", "-U", USER,
                                     "-d", database, "-v", "ON_ERROR_STOP=1"],
                                    stdin=source, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if result.returncode:
            raise Failed(f"SQL import failed: {path.relative_to(ROOT)} (exit {result.returncode})")
        print(f"Imported {path.relative_to(ROOT)}")
    count = sql(state, database, "select count(*) from pg_tables where schemaname='public';").strip()
    print(f"Public tables: {count}")


def seed(state):
    ensure_db(state)
    if state.get("seeded"):
        print("Seed already imported in owned hcmerge database; retained current data.")
        return
    count = sql(state, "hcmerge", "select count(*) from pg_tables where schemaname='public';").strip()
    if count != "0":
        raise Blocked("Owned database contains partial or unknown data; use down/up for a fresh environment.")
    import_seed(state, "hcmerge")
    state["seeded"] = True
    save_state(state)


def fresh_db(state, *, actors_only=False, bundle=None):
    ensure_db(state)
    database = "hcmerge_" + secrets.token_hex(6)
    output(["docker", "exec", state["container"], "createdb", "-U", USER, database])
    import_seed(state, database, actors_only=actors_only, bundle=bundle)
    return database


def test_env(state, database):
    own_container(state)
    env = java_env()
    env.update(PG_HOST="127.0.0.1", PG_PORT=str(state["pg_port"]), PG_USER=USER,
               PG_PASSWORD=state["password"], PG_DATABASE=database,
               HOMECARE_JWT_SECRET=secrets.token_hex(48), HOMECARE_M3_CODE_SECRET=secrets.token_hex(32))
    # Never inherit a caller's alternate Spring datasource or JVM environment.
    for key in list(env):
        if key.startswith("SPRING_") or key in ("SPRING_APPLICATION_JSON", "JAVA_TOOL_OPTIONS",
                                                          "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "MAVEN_OPTS", "MAVEN_ARGS"):
            env.pop(key)
    return env


def proof(name):
    stamp = dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ") + "-" + secrets.token_hex(3)
    path = ROOT / "harness/evidence/runs" / f"{stamp}-{name}"
    path.mkdir(parents=True)
    git = output(["git", "rev-parse", "HEAD"]).stdout.strip()
    dirty = bool(output(["git", "status", "--porcelain"]).stdout.strip())
    data = {"time_utc": stamp.split("-")[0], "git": git, "dirty": dirty, "command": name,
            "platform": sys.platform, "results": {}}
    return path, data


def logged(command, path, *, env=None, cwd=ROOT, timeout=600):
    print(f"Running {command[0]} {command[1] if len(command)>1 else ''}; evidence: {path.relative_to(ROOT)}")
    with path.open("w") as log:
        result = subprocess.run(command, cwd=cwd, env=env, stdout=log, stderr=subprocess.STDOUT,
                                timeout=timeout)
    if result.returncode:
        raise Failed(f"{command[0]} exited {result.returncode}; inspect {path.relative_to(ROOT)}")


def build_backend(state, evidence, *, verify=False):
    ensure_db(state)
    database = fresh_db(state) if verify else "hcmerge"
    env = test_env(state, database)
    logged(["mvn", "-f", "backend/pom.xml", "clean", "verify" if verify else "package"] +
           ([] if verify else ["-DskipTests"]), evidence / "maven.log", env=env)
    return env


def install_frontend(evidence, *, build):
    logged(["pnpm", "install", "--frozen-lockfile"], evidence / "pnpm-install.log", cwd=SHELL)
    if build:
        logged(["pnpm", "build"], evidence / "pnpm-build.log", cwd=SHELL)


def identity(pid):
    result = output(["ps", "-p", str(pid), "-o", "lstart=,command="], check=False)
    return result.stdout.strip() if result.returncode == 0 else ""


def managed_service(state, key):
    entry = state.get(key)
    if not entry:
        return False
    current = identity(entry["pid"])
    if current and current != entry["identity"]:
        raise Blocked(f"{key} PID identity mismatch; refusing to stop or reuse.")
    return bool(current)


def launch(state, key, command, env, cwd, port):
    if managed_service(state, key):
        return state[key]["port"]
    log_path = RUNTIME / f"{key}.log"
    with log_path.open("w") as log:
        proc = subprocess.Popen(command, env=env, cwd=cwd, stdout=log, stderr=subprocess.STDOUT,
                                start_new_session=True)
    state[key] = {"pid": proc.pid, "identity": identity(proc.pid), "port": port}
    save_state(state)
    return port


def wait_http(state, key, path, timeout=60):
    entry = state[key]
    url = f"http://127.0.0.1:{entry['port']}{path}"
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not managed_service(state, key):
            raise Failed(f"{key} exited; see {RUNTIME / (key + '.log')}")
        try:
            with urllib.request.urlopen(url, timeout=2) as response:
                if response.status == 200:
                    return response.read()
        except OSError:
            time.sleep(0.5)
    raise Failed(f"{key} not ready at {url}; see runtime log")


def up(state, evidence):
    seed(state)
    if not managed_service(state, "backend"):
        build_backend(state, evidence, verify=False)
        jar = next((ROOT / "backend/target").glob("home-care-*.jar"))
        runtime_jar = RUNTIME / "backend.jar"
        shutil.copyfile(jar, runtime_jar)
        port = free_port()
        env = test_env(state, "hcmerge")
        launch(state, "backend", ["java", "-jar", str(runtime_jar), f"--server.port={port}",
                                  "--server.address=127.0.0.1"], env, ROOT, port)
    health = json.loads(wait_http(state, "backend", "/api/common/health"))
    if health.get("code") != 0 or health.get("data", {}).get("database") != "UP":
        raise Failed("Backend health API returned a business error.")
    print("Backend health", json.dumps(health.get("data"), ensure_ascii=False))
    if not managed_service(state, "frontend"):
        install_frontend(evidence, build=False)
        # Extend the checked-in Vite config only for the isolated backend port.
        config = RUNTIME / "vite.config.mts"
        source = (SHELL / "vite.config.ts").as_posix()
        config.write_text(f"import base from {json.dumps(source)};\n"
                          f"export default {{...base, root:{json.dumps(str(SHELL))}, server:{{...base.server, "
                          f"proxy:{{...base.server.proxy, '/api':{{...base.server.proxy['/api'],"
                          f"target:'http://127.0.0.1:{state['backend']['port']}'}}}}}}}};\n")
        port = free_port()
        launch(state, "frontend", ["pnpm", "exec", "vite", "--config", str(config),
                                    "--host", "127.0.0.1", "--port", str(port), "--strictPort"],
               os.environ.copy(), SHELL, port)
    wait_http(state, "frontend", "/")
    proxy = json.loads(wait_http(state, "frontend", "/api/common/health"))
    if proxy.get("code") != 0:
        raise Failed("Frontend proxy health failed.")
    modules = json.loads(wait_http(state, "frontend", "/api/common/modules"))
    if modules.get("code") != 0:
        raise Failed("Module listing failed.")
    print(f"Frontend: http://127.0.0.1:{state['frontend']['port']}; mounted modules: {len(modules.get('data', []))}")


def stop_service(state, key):
    if managed_service(state, key):
        pid = state[key]["pid"]
        if os.getpgid(pid) != pid:
            raise Blocked(f"{key} process group identity mismatch.")
        os.killpg(pid, signal.SIGTERM)
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline and identity(pid):
            time.sleep(0.2)
        if identity(pid) and identity(pid) == state[key]["identity"]:
            raise Blocked(f"{key} did not stop; inspect its process group.")
    state.pop(key, None)
    save_state(state)


def down(state):
    stop_service(state, "frontend")
    stop_service(state, "backend")
    if state.get("container"):
        docker_available()
        if own_container(state):
            output(["docker", "rm", "-f", "-v", state["container"]], timeout=60)
        state.clear()
        STATE.unlink(missing_ok=True)
    print("Owned resources stopped; other services untouched.")


def doctor(state):
    missing = []
    for name in ("mvn", "pnpm", "node", "docker", "git"):
        executable = shutil.which(name)
        if executable:
            print(f"{name}: {executable}")
        else:
            missing.append(name)
    try:
        env = java_env()
        print(output(["java", "-version"], env=env).stdout.strip())
        print(output(["mvn", "-v"], env=env).stdout.splitlines()[0])
    except (Blocked, FileNotFoundError) as exc:
        missing.append(str(exc))
    for name, args in (("pnpm", ["--version"]), ("node", ["--version"])):
        if shutil.which(name):
            print(f"{name} {output([name, *args]).stdout.strip()}")
    try:
        docker_available()
        print("Docker daemon available; Harness uses a labeled, loopback-only PG16 container.")
        if state.get("container"):
            info = own_container(state)
            print("Owned database container", "running" if info and info["State"]["Running"] else "stopped")
    except Blocked as exc:
        missing.append(str(exc))
    print("Default service ports (dynamic alternatives will be used if occupied):")
    for port in (5432, 8080, 5173):
        with socket.socket() as sock:
            print(port, "occupied" if sock.connect_ex(("127.0.0.1", port)) == 0 else "free")
    if missing:
        raise Blocked("; ".join(missing))


def contract_check(evidence, env):
    kit = ROOT / "harness/tests/contracts"
    runtime = ROOT / "backend/src/main/java/com/homecare/contract/visit"
    for path in sorted((kit / "java").glob("*.java")):
        normalize = lambda p: "\n".join(line.rstrip() for line in p.read_text().splitlines()).strip()
        if not (runtime / path.name).exists() or normalize(path) != normalize(runtime / path.name):
            raise Failed(f"Shared/public Java contract differs: {path.name}")
    print("8 shared Java contracts match production definitions.")
    classes = evidence / "kit-classes"
    classes.mkdir()
    sources = [*sorted((kit / "java").glob("*.java")),
               *sorted((kit / "mocks/reference").glob("*/*.java")), *sorted((kit / "mocks/java").glob("*.java")),
               kit / "verification/Smoke.java"]
    logged(["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes),
            *map(str, sources)], evidence / "kit-compile.log", env=env)
    logged(["java", "-ea", "-cp", str(classes), "Smoke"], evidence / "kit-smoke.log", env=env)
    logged(["pnpm", "exec", "tsc", "--target", "ES2022", "--strict", "--skipLibCheck",
            "--module", "commonjs", "--outDir", str(classes), *map(str, (kit / "typescript").glob("*.ts"))],
           evidence / "kit-ts.log", cwd=SHELL)
    logged(["node", str(classes / "smoke.js")], evidence / "kit-ts-smoke.log")
    shutil.rmtree(classes)
    logged(["python3", str(kit / "verification/verify.py"), "--structural-only"],
           evidence / "kit-openapi-structure.log")
    logged(["bash", str(kit / "verification/postgres.sh")], evidence / "kit-pg-reference.log")


def check(state, evidence):
    env = build_backend(state, evidence, verify=True)
    # Execute the actual module constraints against an independent seeded database.
    database = fresh_db(state)
    for module in MODULES:
        path = ROOT / "harness/tests/database" / module / "03_verify_constraints.sql"
        sql(state, database, path.read_text())
        print("Verified", path.relative_to(ROOT))
    exported = fresh_db(state, bundle=export_sql())
    tables = "select tablename from pg_tables where schemaname='public' order by tablename"
    if sql(state, exported, tables) != sql(state, database, tables):
        raise Failed("Exported schema differs from application schema")
    for module in MODULES:
        sql(state, exported, (ROOT / "harness/tests/database" / module / "03_verify_constraints.sql").read_text())
    install_frontend(evidence, build=True)
    contract_check(evidence, env)
    # Copy pure-Java runner to evidence so original logs stay untouched.
    tests = ROOT / "harness/tests/integration/dispatch"
    if tests.exists():
        copy = evidence / "m2-domain"
        copy.mkdir()
        for name in ("M2Verification.java", "run_m2_test.py"):
            shutil.copy(tests / name, copy)
        env["HOME_CARE_REPO"] = str(ROOT)
        logged(["python3", str(copy / "run_m2_test.py")], evidence / "m2-domain.log", env=env)
    logged(["python3", "harness/scripts/check_openapi_coverage.py"], evidence / "openapi-coverage.log")
    logged(["python3", "harness/scripts/check_links.py"], evidence / "links.log")
    logged(["python3", "harness/scripts/check_ownership.py"], evidence / "ownership.log")
    branch = output(["git", "branch", "--show-current"], check=False).stdout.strip()
    if branch and branch not in ("main", "develop"):
        logged(["bash", "harness/scripts/check-ownership.sh"], evidence / "branch-ownership.log")
    else:
        print(f"Skipping real-branch ownership check on '{branch or 'DETACHED'}'; synthetic policy check passed.")


def verify(state, evidence, requested, results):
    targets = SCENARIOS if requested == "all" else (requested,)
    for scenario in targets:
        results[scenario] = {"status": "unverified", "reason": "not yet executed"}
    env = build_backend(state, evidence, verify=False)
    jar = next((ROOT / "backend/target").glob("home-care-*.jar"))
    build = evidence / "http-runner"
    build.mkdir()
    with zipfile.ZipFile(jar) as archive:
        for entry in archive.namelist():
            if entry.startswith("BOOT-INF/lib/") and entry.endswith(".jar"):
                archive.extract(entry, build)
    classpath = f"{ROOT / 'backend/target/classes'}:{build / 'BOOT-INF/lib/*'}"
    logged(["javac", "-cp", classpath, "-d", str(build), "harness/tests/e2e/MergeHttpValidation.java"],
           evidence / "http-compile.log", env=env)
    for scenario in targets:
        try:
            database = fresh_db(state, actors_only=True)
            env = test_env(state, database)
            # This is the repository's synthetic demo password, not a personal credential.
            env["HC_ACCEPTANCE_PASSWORD"] = os.environ.get("HC_ACCEPTANCE_PASSWORD", "HomeCare@2026")
            env["HC_PROOF"] = str(evidence)
            logfile = evidence / f"{scenario}.log"
            logged(["java", "-cp", f"{build}:{classpath}", "integration.MergeHttpValidation", scenario],
                   logfile, env=env)
            partial = scenario == "E5" and "SCENARIO E5 PARTIAL" in logfile.read_text()
            marker = f"SCENARIO {scenario} " + ("PARTIAL" if partial else "PASS")
            if marker not in logfile.read_text():
                raise Failed(f"{scenario} did not emit its completion marker.")
            results[scenario] = {"status": "passed", "reason": "real HTTP + PG16 assertions",
                                 "evidence": logfile.name}
            if partial:
                results[scenario].update(status="partial", reason="accepted leave retained but date rescheduled; policy review needed")
        except (Failed, Blocked) as exc:
            results[scenario] = {"status": "failed" if isinstance(exc, Failed) else "blocked", "reason": str(exc)}
    shutil.rmtree(build)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=("doctor", "up", "seed", "check", "verify", "down", "export-sql"))
    parser.add_argument("scenario", nargs="?", choices=(*SCENARIOS, "all"))
    args = parser.parse_args()
    if (args.command == "verify") != bool(args.scenario):
        parser.error("verify requires a scenario; other commands take no scenario")
    RUNTIME.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (RUNTIME / "lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        state = read_state()
        evidence, meta = proof(args.command + ("-" + args.scenario if args.scenario else ""))
        try:
            if args.command == "export-sql":
                export_sql()
            elif args.command == "doctor":
                doctor(state)
            elif args.command == "up":
                up(state, evidence)
            elif args.command == "seed":
                seed(state)
            elif args.command == "check":
                check(state, evidence)
            elif args.command == "verify":
                verify(state, evidence, args.scenario, meta["results"])
            elif args.command == "down":
                down(state)
            if not meta["results"]:
                meta["results"][args.command] = {"status": "passed"}
        except (Blocked, Failed, subprocess.TimeoutExpired, FileNotFoundError) as exc:
            status = "failed" if isinstance(exc, Failed) else "blocked"
            if meta["results"]:
                for item in meta["results"].values():
                    if item["status"] == "unverified":
                        item.update(status=status, reason=str(exc))
            else:
                meta["results"][args.command] = {"status": status, "reason": str(exc)}
            print(f"{status.upper()}: {exc}")
        finally:
            (evidence / "result.json").write_text(json.dumps(meta, ensure_ascii=False, indent=2) + "\n")
            for name, result in meta["results"].items():
                print(f"{name}: {result['status'].upper()} {result.get('reason', '')}")
            print(f"Evidence: {evidence.relative_to(ROOT)}")
        statuses = {item["status"] for item in meta["results"].values()}
        return 1 if "failed" in statuses else 2 if statuses - {"passed"} else 0


if __name__ == "__main__":
    sys.exit(main())
