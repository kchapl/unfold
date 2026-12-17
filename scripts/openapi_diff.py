#!/usr/bin/env python3
"""Compare the Flask OpenAPI snapshot with the OpenAPI document emitted by Tapir.

The Flask snapshot is contract/openapi.yaml. The new document is emitted by
sbt generateOpenApi to server/target/openapi.json. PyYAML accepts both YAML
and JSON, so the same loader reads both documents.

At Step 3 the new document is expected to miss endpoints that are not stubbed
yet. Use --allow-missing to let CI report those missing operations without
failing; extra operations and differences in shared operations still fail.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
HTTP_METHODS = {"get", "put", "post", "delete", "options", "head", "patch", "trace"}


def load(path: Path) -> dict[str, Any]:
    if not path.exists():
        raise SystemExit(f"OpenAPI file not found: {path}")
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or "paths" not in data:
        raise SystemExit(f"Not an OpenAPI document with paths: {path}")
    return data


def operations(document: dict[str, Any]) -> dict[tuple[str, str], dict[str, Any]]:
    result: dict[tuple[str, str], dict[str, Any]] = {}
    for path, path_item in (document.get("paths") or {}).items():
        if not isinstance(path_item, dict):
            continue
        for method, operation in path_item.items():
            if method.lower() in HTTP_METHODS and isinstance(operation, dict):
                result[(method.upper(), path)] = operation
    return result


def parameters(operation: dict[str, Any]) -> dict[tuple[str, str], dict[str, Any]]:
    result: dict[tuple[str, str], dict[str, Any]] = {}
    for parameter in operation.get("parameters") or []:
        if isinstance(parameter, dict):
            location = str(parameter.get("in", ""))
            name = str(parameter.get("name", ""))
            if location.lower() == "header":
                name = name.lower()
            key = (location, name)
            result[key] = {
                "required": bool(parameter.get("required", False)),
                "schema": parameter.get("schema"),
            }
    return result


def format_parameter(value: dict[str, Any]) -> str:
    return json.dumps(value, sort_keys=True)


def request_body(operation: dict[str, Any]) -> dict[str, Any]:
    body = operation.get("requestBody")
    return body if isinstance(body, dict) else {}


def response_map(operation: dict[str, Any]) -> dict[str, Any]:
    responses = operation.get("responses")
    return responses if isinstance(responses, dict) else {}


def content_map(container: dict[str, Any]) -> dict[str, Any]:
    content = container.get("content")
    return content if isinstance(content, dict) else {}


# Tapir cannot express additionalProperties, and its output omits annotation
# keywords such as title and description. The diff ignores those keys and
# compares the resolved type, properties, required list, items, and combinators.
IGNORED_SCHEMA_KEYS = {
    "additionalProperties",
    "default",
    "deprecated",
    "description",
    "example",
    "examples",
    "externalDocs",
    "readOnly",
    "title",
    "writeOnly",
    "xml",
}


def resolve_ref(document: dict[str, Any], ref: str = "") -> dict[str, Any] | None:
    if not ref.startswith("#/"):
        raise SystemExit(f"Unsupported $ref outside the document: {ref}")
    node: Any = document
    for part in ref[2:].split("/"):
        part = part.replace("~1", "/").replace("~0", "~")
        if not isinstance(node, dict) or part not in node:
            raise SystemExit(f"Unresolved $ref: {ref}")
        node = node[part]
    return node if isinstance(node, dict) else None


def normalize_type(value: Any) -> Any:
    if isinstance(value, list):
        types = sorted(str(item) for item in value)
        return types[0] if len(types) == 1 else types
    return value


def canonical_schema(
    document: dict[str, Any], schema: Any, seen_refs: tuple[str, ...] = ()
) -> Any:
    if not isinstance(schema, dict):
        return schema
    ref = schema.get("$ref")
    if isinstance(ref, str):
        if ref in seen_refs:
            base: Any = {"$ref": ref}
        else:
            resolved = resolve_ref(document, ref)
            base = canonical_schema(document, resolved, seen_refs + (ref,))
        siblings = {
            key: value for key, value in schema.items() if key != "$ref"
        }
        sibling_schema = canonical_schema(document, siblings, seen_refs)
        if not sibling_schema:
            return base
        if not base:
            return sibling_schema
        return {
            "allOf": sorted(
                [base, sibling_schema], key=lambda item: json.dumps(item, sort_keys=True)
            )
        }

    result: dict[str, Any] = {}
    for key, value in schema.items():
        if key in IGNORED_SCHEMA_KEYS:
            continue
        if key == "type":
            result[key] = normalize_type(value)
        elif key == "required" and isinstance(value, list):
            result[key] = sorted(str(item) for item in value)
        elif key == "enum" and isinstance(value, list):
            result[key] = sorted(
                value, key=lambda item: json.dumps(item, sort_keys=True)
            )
        elif key == "properties" and isinstance(value, dict):
            result[key] = {
                name: canonical_schema(document, sub_schema, seen_refs)
                for name, sub_schema in value.items()
            }
        elif key == "items":
            result[key] = canonical_schema(document, value, seen_refs)
        elif key in ("anyOf", "oneOf", "allOf") and isinstance(value, list):
            variants = [canonical_schema(document, item, seen_refs) for item in value]
            result[key] = sorted(
                variants, key=lambda item: json.dumps(item, sort_keys=True)
            )
        elif isinstance(value, dict):
            result[key] = canonical_schema(document, value, seen_refs)
        else:
            result[key] = value
    return result


def canonical_json(document: dict[str, Any], schema: Any) -> str:
    return json.dumps(canonical_schema(document, schema), sort_keys=True)


def canonical_security(document: dict[str, Any], operation: dict[str, Any]) -> list[Any]:
    requirements = operation.get("security")
    if requirements is None:
        requirements = document.get("security") or []
    if not isinstance(requirements, list):
        return []
    result: list[dict[str, list[str]]] = []
    for requirement in requirements:
        if isinstance(requirement, dict):
            result.append(
                {
                    str(name): sorted(str(scope) for scope in (scopes or []))
                    for name, scopes in requirement.items()
                }
            )
    return sorted(result, key=lambda item: json.dumps(item, sort_keys=True))


def security_scheme_names(requirements: list[Any]) -> set[str]:
    return {
        name
        for requirement in requirements
        if isinstance(requirement, dict)
        for name in requirement
    }


def security_schemes(document: dict[str, Any]) -> dict[str, Any]:
    components = document.get("components")
    if isinstance(components, dict) and isinstance(components.get("securitySchemes"), dict):
        return components["securitySchemes"]
    return {}


def canonical_scheme(scheme: Any) -> str:
    if isinstance(scheme, dict):
        scheme = {key: value for key, value in scheme.items() if key != "description"}
    return json.dumps(scheme, sort_keys=True)


def compare_headers(
    label: str,
    snapshot: dict[str, Any],
    generated: dict[str, Any],
    left: dict[str, Any],
    right: dict[str, Any],
    differences: list[str],
) -> None:
    left_headers = left.get("headers")
    right_headers = right.get("headers")
    left_map = (
        {str(name).lower(): value for name, value in left_headers.items()}
        if isinstance(left_headers, dict)
        else {}
    )
    right_map = (
        {str(name).lower(): value for name, value in right_headers.items()}
        if isinstance(right_headers, dict)
        else {}
    )
    left_names, right_names = set(left_map), set(right_map)
    if left_names != right_names:
        differences.append(
            f"{label}: headers differ; missing={format_set(left_names - right_names)}, "
            f"extra={format_set(right_names - left_names)}"
        )
    for name in sorted(left_names & right_names):
        left_header, right_header = left_map[name], right_map[name]
        if not isinstance(left_header, dict) or not isinstance(right_header, dict):
            continue
        left_value = {
            "required": bool(left_header.get("required", False)),
            "schema": canonical_json(snapshot, left_header.get("schema")),
        }
        right_value = {
            "required": bool(right_header.get("required", False)),
            "schema": canonical_json(generated, right_header.get("schema")),
        }
        if left_value != right_value:
            differences.append(
                f"{label}: header {name} differs; snapshot={json.dumps(left_value, sort_keys=True)} "
                f"generated={json.dumps(right_value, sort_keys=True)}"
            )


def compare_content(
    label: str,
    snapshot: dict[str, Any],
    generated: dict[str, Any],
    left: dict[str, Any],
    right: dict[str, Any],
    differences: list[str],
) -> None:
    left_content = content_map(left)
    right_content = content_map(right)
    left_types = {str(key) for key in left_content}
    right_types = {str(key) for key in right_content}
    if left_types != right_types:
        differences.append(
            f"{label}: media types differ; missing={format_set(left_types - right_types)}, "
            f"extra={format_set(right_types - left_types)}"
        )
    for media_type in sorted(left_types & right_types):
        left_schema = canonical_json(snapshot, left_content[media_type].get("schema"))
        right_schema = canonical_json(generated, right_content[media_type].get("schema"))
        if left_schema != right_schema:
            differences.append(
                f"{label} {media_type}: schema differs; snapshot={left_schema} "
                f"generated={right_schema}"
            )


def format_set(values: set[Any]) -> str:
    if not values:
        return "(none)"
    return ", ".join(str(value) for value in sorted(values, key=str))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--snapshot", default=str(ROOT / "contract" / "openapi.yaml"))
    parser.add_argument("--generated", default=str(ROOT / "server" / "target" / "openapi.json"))
    parser.add_argument(
        "--allow-missing",
        action="store_true",
        help="Exit 0 when the only difference is operations missing from the new document.",
    )
    args = parser.parse_args()

    snapshot_path = Path(args.snapshot)
    generated_path = Path(args.generated)
    snapshot = load(snapshot_path)
    generated = load(generated_path)

    expected = operations(snapshot)
    actual = operations(generated)

    missing = sorted(set(expected) - set(actual))
    extra = sorted(set(actual) - set(expected))
    shared = sorted(set(expected) & set(actual))

    shared_differences: list[str] = []
    referenced_schemes: set[str] = set()
    for key in shared:
        method, path = key
        left = expected[key]
        right = actual[key]
        label = f"{method} {path}"
        left_security = canonical_security(snapshot, left)
        right_security = canonical_security(generated, right)
        if left_security != right_security:
            shared_differences.append(
                f"{label}: security differs; snapshot={json.dumps(left_security, sort_keys=True)} "
                f"generated={json.dumps(right_security, sort_keys=True)}"
            )
        referenced_schemes.update(security_scheme_names(left_security))
        referenced_schemes.update(security_scheme_names(right_security))
        left_params, right_params = parameters(left), parameters(right)
        left_keys, right_keys = set(left_params), set(right_params)
        if left_keys != right_keys:
            shared_differences.append(
                f"{label}: parameters differ; missing={format_set(left_keys - right_keys)}, "
                f"extra={format_set(right_keys - left_keys)}"
            )
        for key in sorted(left_keys & right_keys):
            left_parameter = {
                "required": left_params[key]["required"],
                "schema": canonical_json(snapshot, left_params[key]["schema"]),
            }
            right_parameter = {
                "required": right_params[key]["required"],
                "schema": canonical_json(generated, right_params[key]["schema"]),
            }
            if left_parameter != right_parameter:
                shared_differences.append(
                    f"{label}: parameter {key[0]} {key[1]} differs; "
                    f"snapshot={format_parameter(left_parameter)} "
                    f"generated={format_parameter(right_parameter)}"
                )
        left_body, right_body = request_body(left), request_body(right)
        left_required = bool(left_body.get("required", False))
        right_required = bool(right_body.get("required", False))
        if left_required != right_required:
            shared_differences.append(
                f"{label}: request body required differs; snapshot={left_required} "
                f"generated={right_required}"
            )
        compare_content(
            f"{label}: request body",
            snapshot,
            generated,
            left_body,
            right_body,
            shared_differences,
        )
        left_responses, right_responses = response_map(left), response_map(right)
        left_codes = {str(code) for code in left_responses}
        right_codes = {str(code) for code in right_responses}
        if left_codes != right_codes:
            shared_differences.append(
                f"{label}: response codes differ; missing={format_set(left_codes - right_codes)}, "
                f"extra={format_set(right_codes - left_codes)}"
            )
        for code in sorted(left_codes & right_codes):
            left_response = left_responses[code]
            right_response = right_responses[code]
            if not isinstance(left_response, dict) or not isinstance(right_response, dict):
                continue
            compare_content(
                f"{label}: response {code}",
                snapshot,
                generated,
                left_response,
                right_response,
                shared_differences,
            )
            compare_headers(
                f"{label}: response {code}",
                snapshot,
                generated,
                left_response,
                right_response,
                shared_differences,
            )

    snapshot_schemes = security_schemes(snapshot)
    generated_schemes = security_schemes(generated)
    for name in sorted(referenced_schemes):
        left_scheme = snapshot_schemes.get(name)
        right_scheme = generated_schemes.get(name)
        if left_scheme is None or right_scheme is None:
            shared_differences.append(
                f"security scheme {name} differs; snapshot={'present' if left_scheme is not None else 'missing'} "
                f"generated={'present' if right_scheme is not None else 'missing'}"
            )
        elif canonical_scheme(left_scheme) != canonical_scheme(right_scheme):
            shared_differences.append(
                f"security scheme {name} differs; snapshot={canonical_scheme(left_scheme)} "
                f"generated={canonical_scheme(right_scheme)}"
            )

    print("OpenAPI contract diff")
    print(f"  snapshot:  {snapshot_path.relative_to(ROOT) if snapshot_path.is_relative_to(ROOT) else snapshot_path} ({len(expected)} operations)")
    print(f"  generated: {generated_path.relative_to(ROOT) if generated_path.is_relative_to(ROOT) else generated_path} ({len(actual)} operations)")
    print()

    if missing:
        print(f"Missing operations ({len(missing)}):")
        for method, path in missing:
            print(f"  {method} {path}")
    else:
        print("Missing operations (0)")

    if extra:
        print(f"\nExtra operations ({len(extra)}):")
        for method, path in extra:
            print(f"  {method} {path}")
    else:
        print("\nExtra operations (0)")

    if shared_differences:
        print(f"\nDifferences in shared operations ({len(shared_differences)}):")
        for line in shared_differences:
            print(f"  {line}")
    else:
        print("\nDifferences in shared operations (0)")

    failed = bool(extra or shared_differences or (missing and not args.allow_missing))
    if failed:
        print("\nResult: differences found.")
    elif missing and args.allow_missing:
        print(
            f"\nResult: {len(missing)} operation(s) still missing on the Scala server; "
            "allowed at this step."
        )
    else:
        print("\nResult: no differences.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
