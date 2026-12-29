"""Run from any directory with the dependencies listed in README.md."""
import argparse
import json
import re
from decimal import Decimal
from pathlib import Path
parser = argparse.ArgumentParser()
parser.add_argument("--structural-only", action="store_true",
                    help="Check operation/client/dictionary consistency without third-party schema validators")
args = parser.parse_args()
if not args.structural_only:
    from openapi_spec_validator import validate
    from jsonschema import Draft202012Validator, FormatChecker

kit = Path(__file__).resolve().parents[1]
root = kit.parents[2]
design = root / "archive/design/baseline/development-design"
spec = json.loads((kit / "openapi/home-care.json").read_text())
if not args.structural_only:
    validate(spec)
operations = {}
client = (kit / "typescript/client.ts").read_text()
for path, methods in spec["paths"].items():
    module = 1 if path.startswith("/api/common/") else int(path[6])
    doc = next(design.glob(f"m{module}-*/04-backend-design.md")).read_text()
    for method, op in methods.items():
        name = op["operationId"]
        assert name not in operations and f"{method.upper()} {path}`" in doc, name
        target = re.sub(r"\{(\w+)\}", lambda m: "${encodeURIComponent("+m[1]+")}", path)
        assert f"{name}: (" in client and f"`{target}`" in client, name
        operations[name] = op

schemas = json.loads((kit / "openapi/home-care.json").read_text(), parse_float=Decimal)["components"]["schemas"]
def check(content, value):
    node = content["content"]["application/json"]
    schema = dict(node["schema"], components={"schemas": schemas})
    Draft202012Validator(schema, format_checker=FormatChecker()).validate(value)

samples = list((kit / "mocks").glob("*.json"))
assert len(samples) >= 12
for path in samples:
    fixture = json.loads(path.read_text(), parse_float=Decimal)
    op = operations[fixture["operationId"]]
    assert str(fixture["status"]) in op["responses"], path
    if not args.structural_only:
        if "requestBody" in op:
            check(op["requestBody"], fixture["request"])
        check(op["responses"][str(fixture["status"])], fixture["response"])
print(f"PASS OpenAPI {len(operations)} operations, {len(samples)} samples; mode=" + ("structural (schema validation not run)" if args.structural_only else "full schema validation"))

modules = sorted(design.glob("m?-*"))
assert len(modules) == 4
for module in modules:
    assert sorted(p.name[:2] for p in module.glob("*.md")) == [f"0{i}" for i in range(8)]
    sql = (kit / "database" / module.name.replace("-", "_") / "01_schema.sql").read_text()
    dictionary = (module / "03-data-model.md").read_text()
    for name, body in re.findall(r"CREATE TABLE (\w+) \((.*?)\n\);", sql, re.S):
        section = dictionary.split("### " + name + "\n")[1].split("### ")[0]
        for field in re.findall(r"^    ([a-z]\w*) ", body, re.M):
            assert f"`{field}`" in section, (module, name, field)
    for sql_type, schema_name in (("m2_reservation","ReservationState"),("m3_work_order","OrderState"),("m4_service_contract","ContractState"),("m2_once_settlement","BillState"),("m4_period_settlement","BillState")):
        if "CREATE TABLE "+sql_type+" (" not in sql:
            continue
        fragment = sql.split("CREATE TABLE "+sql_type+" (")[1].split(");")[0]
        values = re.search(r"status IN \(([^)]+)\)",fragment)[1]
        assert set(re.findall("'([A-Z_]+)'",values)) == set(schemas[schema_name]["enum"])
docs = list(design.rglob("*.md")) + list(kit.rglob("*.md")) + list((root / "docs/decisions").glob("ADR-00[3-6]*.md"))
for page in docs:
    for href in re.findall(r"\]\(([^)]+)\)",page.read_text()):
        if "://" not in href:
            target = (page.parent / href.split("#")[0]).resolve()
            if not target.exists() and page.is_relative_to(root / "archive"):
                historical = root / page.relative_to(root / "archive")
                target = (historical.parent / href.split("#")[0]).resolve()
                if target.is_relative_to(root / "docs/baseline"):
                    target = root / "archive" / target.relative_to(root)
            assert target.exists(), (page, href)
print(f"PASS links in {len(docs)} pages, module dictionaries and status enums")
