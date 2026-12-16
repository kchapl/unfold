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


def normalize_path(path: str) -> str:
    if len(path) > 1 and path.endswith("/"):
        return path.rstrip("/")
    return path


def operations(document: dict[str, Any]) -> dict[tuple[str, str], dict[str, Any]]:
    result: dict[tuple[str, str], dict[str, Any]] = {}
    for path, path_item in (document.get("paths") or {}).items():
        if not isinstance(path_item, dict):
            continue
        normalized = normalize_path(path)
        for method, operation in path_item.items():
            if method.lower() in HTTP_METHODS and isinstance(operation, dict):
                result[(method.upper(), normalized)] = operation
    return result


def parameters(operation: dict[str, Any]) -> dict[tuple[str, str], dict[str, Any]]:
    result: dict[tuple[str, str], dict[str, Any]] = {}
    for parameter in operation.get("parameters") or []:
        if isinstance(parameter, dict):
            key = (str(parameter.get("in", "")), str(parameter.get("name", "")))
            result[key] = {
                "required": bool(parameter.get("required", False)),
                "schema": parameter.get("schema"),
            }
    return result


def format_parameter(value: dict[str, Any]) -> str:
    return json.dumps(value, sort_keys=True)


def request_content_types(operation: dict[str, Any]) -> set[str]:
    body = operation.get("requestBody")
    if not isinstance(body, dict):
        return set()
    content = body.get("content")
    return set(content.keys()) if isinstance(content, dict) else set()


def response_codes(operation: dict[str, Any]) -> set[str]:
    responses = operation.get("responses")
    return {str(code) for code in responses.keys()} if isinstance(responses, dict) else set()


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
    for key in shared:
        method, path = key
        left = expected[key]
        right = actual[key]
        label = f"{method} {path}"
        left_params, right_params = parameters(left), parameters(right)
        left_keys, right_keys = set(left_params), set(right_params)
        if left_keys != right_keys:
            shared_differences.append(
                f"{label}: parameters differ; missing={format_set(left_keys - right_keys)}, "
                f"extra={format_set(right_keys - left_keys)}"
            )
        for key in sorted(left_keys & right_keys):
            if left_params[key] != right_params[key]:
                shared_differences.append(
                    f"{label}: parameter {key[0]} {key[1]} differs; "
                    f"snapshot={format_parameter(left_params[key])} "
                    f"generated={format_parameter(right_params[key])}"
                )
        left_bodies, right_bodies = request_content_types(left), request_content_types(right)
        if left_bodies != right_bodies:
            shared_differences.append(
                f"{label}: request body content types differ; missing={format_set(left_bodies - right_bodies)}, "
                f"extra={format_set(right_bodies - left_bodies)}"
            )
        left_responses, right_responses = response_codes(left), response_codes(right)
        if left_responses != right_responses:
            shared_differences.append(
                f"{label}: response codes differ; missing={format_set(left_responses - right_responses)}, "
                f"extra={format_set(right_responses - left_responses)}"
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
