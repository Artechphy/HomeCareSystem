"""Verify 100% parity between OpenAPI operations and Spring @RestController endpoints."""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
OPENAPI = ROOT / "harness/tests/contracts/openapi/home-care.json"
CONTROLLERS = ROOT / "backend/src/main/java/com/homecare"

HTTP_METHODS = {"get", "post", "put", "patch", "delete"}
MAPPING_RE = re.compile(
    r"@(Get|Post|Put|Patch|Delete|Request)Mapping\s*(?:\(([^)]*)\))?",
    re.S,
)


def normalize_path(path: str) -> str:
    cleaned = re.sub(r"/{2,}", "/", path.strip())
    if len(cleaned) > 1 and cleaned.endswith("/"):
        cleaned = cleaned[:-1]
    return re.sub(r"\{[^}]+\}", "{}", cleaned)


def extract_paths(args: str | None) -> list[str]:
    if not args or not args.strip():
        return [""]
    # Remove named non-path attributes like produces/consumes/params/headers/method
    cleaned = re.sub(r"\b(?:method|produces|consumes|params|headers)\s*=\s*(?:\{[^}]*\}|[^,]+)", "", args)
    strings = re.findall(r'"([^"]*)"', cleaned)
    return strings if strings else [""]


def extract_request_methods(args: str | None) -> list[str]:
    if not args:
        return []
    found = re.findall(r"RequestMethod\.(GET|POST|PUT|PATCH|DELETE)", args)
    return [m.lower() for m in found]


def collect_openapi() -> dict[tuple[str, str], str]:
    spec = json.loads(OPENAPI.read_text(encoding="utf-8"))
    ops: dict[tuple[str, str], str] = {}
    for raw_path, methods in spec.get("paths", {}).items():
        for method, meta in methods.items():
            m = method.lower()
            if m in HTTP_METHODS:
                ops[(m.upper(), normalize_path(raw_path))] = f"{m.upper()} {raw_path} ({meta.get('operationId', '')})"
    return ops


def collect_controllers() -> dict[tuple[str, str], str]:
    endpoints: dict[tuple[str, str], str] = {}
    for java_file in sorted(CONTROLLERS.rglob("*.java")):
        src = java_file.read_text(encoding="utf-8")
        # Strip line and block comments so commented-out annotations are ignored.
        src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
        src = re.sub(r"//.*", "", src)
        class_match = re.search(r"\bclass\s+\w+", src)
        if not class_match:
            continue
        header = src[:class_match.start()]
        body = src[class_match.start():]
        if "@RestController" not in header and "@Controller" not in header:
            continue

        base_paths = [""]
        for kind, args in MAPPING_RE.findall(header):
            if kind == "Request":
                base_paths = extract_paths(args)

        for kind, args in MAPPING_RE.findall(body):
            if kind == "Request":
                methods = extract_request_methods(args)
                if not methods:
                    continue
            else:
                methods = [kind.lower()]
            sub_paths = extract_paths(args)
            for base in base_paths:
                for sub in sub_paths:
                    full = "/" + "/".join(p.strip("/") for p in (base, sub) if p.strip("/"))
                    norm = normalize_path(full)
                    for m in methods:
                        endpoints[(m.upper(), norm)] = f"{m.upper()} {full} [{java_file.relative_to(ROOT)}]"
    return endpoints


def main() -> int:
    openapi_ops = collect_openapi()
    ctrl_ops = collect_controllers()

    missing = sorted(set(openapi_ops) - set(ctrl_ops))
    extra = sorted(set(ctrl_ops) - set(openapi_ops))
    matched = len(set(openapi_ops) & set(ctrl_ops))

    if missing:
        print("FAIL Missing OpenAPI operations in Spring Controllers:")
        for key in missing:
            print(f"  - {openapi_ops[key]}")
    if extra:
        print("FAIL Extra undocumented Spring Controller endpoints:")
        for key in extra:
            print(f"  - {ctrl_ops[key]}")

    if missing or extra:
        print(
            f"Summary: {matched}/{len(openapi_ops)} matched, {len(missing)} missing, {len(extra)} extra"
        )
        return 1

    print(
        f"PASS OpenAPI coverage: {matched}/{len(openapi_ops)} operations matched (0 missing, 0 extra)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
