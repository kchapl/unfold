#!/usr/bin/env python3
"""Send recorded contract requests to Flask and the new server, and diff the bodies.

Each fixture in contract/fixtures/ has a self-contained case: setup requests
that reset and seed state, one request, and the response Flask gave. This
script replays those steps against both servers (each server keeps its own
state) and compares status, recorded headers, media types, JSON bodies, and CSV
bodies. A case whose setup fails is reported as blocked, not compared.

Cases marked "parity": false use a stubbed provider, a background job, or a
session that the TEST_MODE harness cannot reproduce; they are listed as skipped.

At Step 3 most endpoints are not implemented on the Scala server yet, so the
output is expected to list them as missing.
"""

from __future__ import annotations

import argparse
import copy
import http.cookiejar
import json
import os
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from typing import Any

from contract_common import normalize_csrf_cookie

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_FIXTURES = ROOT / "contract" / "fixtures"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):  # type: ignore[no-untyped-def]
        return None


class Client:
    """One server's URL, cookies, and no-redirect opener for a single case."""

    def __init__(self, base_url: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.opener = urllib.request.build_opener(
            NoRedirect,
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()),
        )

    def send(self, entry: dict[str, Any], timeout: float = 10.0) -> dict[str, Any]:
        url = self.base_url + entry["path"]
        headers = dict(entry.get("headers") or {})
        data: bytes | None = None
        if "json" in entry:
            data = json.dumps(entry["json"]).encode("utf-8")
            headers.setdefault("Content-Type", "application/json")
        elif "multipart" in entry:
            data, content_type = encode_multipart(entry["multipart"])
            headers.setdefault("Content-Type", content_type)
        request = urllib.request.Request(url, data=data, headers=headers, method=entry["method"])
        try:
            response = self.opener.open(request, timeout=timeout)
        except urllib.error.HTTPError as error:
            response = error
        except urllib.error.URLError as error:
            raise RuntimeError(f"Could not reach {url}: {error.reason}") from error

        body_bytes = response.read()
        content_type = response.headers.get("Content-Type", "")
        mimetype = content_type.split(";", 1)[0].strip().lower()
        headers: dict[str, str] = {}
        for header in ("Location", "Content-Disposition", "Cache-Control"):
            value = response.headers.get(header)
            if value is not None:
                headers[header.lower()] = value
        csrf_cookies: list[str] = []
        csrf_cookie_tokens: list[str] = []
        for value in response.headers.get_all("Set-Cookie") or []:
            if value.lower().startswith("csrf_token="):
                token = value.partition(";")[0].partition("=")[2]
                csrf_cookie_tokens.append(token)
                csrf_cookies.append(normalize_csrf_cookie(value))
        if csrf_cookies:
            headers["set-cookie"] = ", ".join(csrf_cookies)
        text = body_bytes.decode("utf-8", errors="replace")
        parsed: Any = None
        if mimetype == "application/json" and text:
            try:
                parsed = json.loads(text)
            except json.JSONDecodeError:
                parsed = None
        return {
            "status": response.status,
            "mimetype": mimetype,
            "headers": headers,
            "csrf_cookie_tokens": csrf_cookie_tokens,
            "body": parsed if parsed is not None else text,
            "raw_text": text,
        }


def encode_multipart(multipart: dict[str, Any]) -> tuple[bytes, str]:
    boundary = f"----unfold-contract-{uuid.uuid4().hex}"
    chunks: list[bytes] = []
    for name, value in (multipart.get("fields") or {}).items():
        chunks.append(f"--{boundary}\r\n".encode())
        chunks.append(f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode())
        chunks.append(str(value).encode("utf-8"))
        chunks.append(b"\r\n")
    for name, file_spec in (multipart.get("files") or {}).items():
        filename = file_spec.get("filename", "")
        content = str(file_spec.get("content", "")).encode("utf-8")
        chunks.append(f"--{boundary}\r\n".encode())
        chunks.append(
            f'Content-Disposition: form-data; name="{name}"; filename="{filename}"\r\n'.encode()
        )
        chunks.append(b"Content-Type: application/octet-stream\r\n\r\n")
        chunks.append(content)
        chunks.append(b"\r\n")
    chunks.append(f"--{boundary}--\r\n".encode())
    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


_MISSING = object()
_IGNORED = "<ignored>"


def check_csrf_cookie_body(
    response: dict[str, Any], label: str, differences: list[str]
) -> None:
    body = response.get("body")
    if not isinstance(body, dict) or "csrf_token" not in body:
        return
    tokens = response.get("csrf_cookie_tokens") or []
    if not tokens:
        return
    body_token = body.get("csrf_token")
    if isinstance(body_token, str) and body_token not in tokens:
        differences.append(f"{label} csrf_token body does not match csrf_token cookie")


def json_type_name(value: Any) -> str:
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "boolean"
    if isinstance(value, (int, float)):
        return "number"
    if isinstance(value, str):
        return "string"
    if isinstance(value, list):
        return "array"
    if isinstance(value, dict):
        return "object"
    return type(value).__name__


def json_equal(left: Any, right: Any) -> bool:
    if json_type_name(left) != json_type_name(right):
        return False
    if isinstance(left, dict):
        return left.keys() == right.keys() and all(
            json_equal(left[key], right[key]) for key in left
        )
    if isinstance(left, list):
        return len(left) == len(right) and all(
            json_equal(a, b) for a, b in zip(left, right)
        )
    return left == right


def lookup(value: Any, parts: list[str]) -> Any:
    current = value
    for part in parts:
        if not isinstance(current, dict) or part not in current:
            return _MISSING
        current = current[part]
    return current


def assign(value: Any, parts: list[str], replacement: Any) -> None:
    current = value
    for part in parts[:-1]:
        current = current[part]
    current[parts[-1]] = replacement


def mask_ignored(
    value: Any,
    ignored: list[str],
    recorded: Any,
    label: str,
    differences: list[str],
) -> Any:
    if not ignored:
        return value
    result = copy.deepcopy(value)
    for path in ignored:
        parts = path.split(".")
        expected = lookup(recorded, parts)
        if expected is _MISSING:
            differences.append(f"recorded body missing ignored field {path}")
            continue
        actual = lookup(value, parts)
        if actual is _MISSING:
            differences.append(f"{label} body missing ignored field {path}")
            continue
        actual_type = json_type_name(actual)
        expected_type = json_type_name(expected)
        if actual_type != expected_type:
            differences.append(
                f"{label} body field {path} has type {actual_type}; "
                f"expected {expected_type}"
            )
            continue
        assign(result, parts, _IGNORED)
    return result


def preview(value: Any, limit: int = 180) -> str:
    text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False, sort_keys=True)
    text = text.replace("\n", "\\n")
    return text if len(text) <= limit else text[:limit] + "..."


def compare_case(
    flask_url: str,
    new_url: str,
    case: dict[str, Any],
) -> tuple[str | None, dict[str, Any]]:
    flask_client = Client(flask_url)
    new_client = Client(new_url)
    setup = case.get("setup") or []
    for index, step in enumerate(setup, 1):
        expected_setup_status = (step.get("response") or {}).get("status")
        for label, client in (("Flask", flask_client), ("New", new_client)):
            response = client.send(step)
            if expected_setup_status is not None:
                if response["status"] != expected_setup_status:
                    return "blocked", {
                        "details": [
                            f"setup step {index} {label} {step['method']} {step['path']} "
                            f"returned {response['status']}; expected {expected_setup_status}"
                        ]
                    }
            elif response["status"] >= 400:
                return "blocked", {
                    "details": [
                        f"setup step {index} {label} {step['method']} {step['path']} "
                        f"returned {response['status']}"
                    ]
                }

    flask = flask_client.send(case["request"])
    new = new_client.send(case["request"])
    recorded = case["response"]
    ignored = case.get("ignore") or []

    differences: list[str] = []
    if flask["status"] != recorded["status"]:
        differences.append(
            f"Flask status {flask['status']} does not match recorded {recorded['status']}"
        )

    expected_status = recorded["status"]
    if (
        new["status"] == 404
        and new["mimetype"] != "application/json"
        and expected_status != 404
    ):
        return "missing", {
            "details": [
                f"status flask={flask['status']} new=404 (not implemented on the new server)"
            ],
            "flask": flask,
            "new": new,
        }
    if new["status"] != expected_status:
        differences.append(f"status flask={flask['status']} new={new['status']}")

    recorded_headers = recorded.get("headers") or {}
    for header, expected in recorded_headers.items():
        if flask["headers"].get(header) != expected:
            differences.append(
                f"Flask {header} {flask['headers'].get(header)!r} does not match recorded {expected!r}"
            )
        if new["headers"].get(header) != expected:
            differences.append(
                f"{header} flask={flask['headers'].get(header)!r} new={new['headers'].get(header)!r}"
            )

    check_csrf_cookie_body(flask, "Flask", differences)
    check_csrf_cookie_body(new, "New", differences)

    mimetype = recorded.get("mimetype", "")
    if mimetype:
        if flask["mimetype"] != mimetype:
            differences.append(
                f"Flask content type {flask['mimetype'] or '(none)'} does not match recorded {mimetype}"
            )
        if new["mimetype"] != mimetype:
            differences.append(
                f"content type flask={mimetype} new={new['mimetype'] or '(none)'}"
            )
    if mimetype == "application/json":
        if flask["mimetype"] == mimetype and new["mimetype"] == mimetype:
            environment_fields = case.get("environment_fields") or []
            recorded_ignored = ignored + environment_fields
            recorded_body = mask_ignored(
                recorded.get("body"),
                recorded_ignored,
                recorded.get("body"),
                "Recorded",
                differences,
            )
            flask_recorded_body = mask_ignored(
                flask["body"],
                recorded_ignored,
                recorded.get("body"),
                "Flask",
                differences,
            )
            new_recorded_body = mask_ignored(
                new["body"],
                recorded_ignored,
                recorded.get("body"),
                "New",
                differences,
            )
            flask_body = mask_ignored(
                flask["body"], ignored, recorded.get("body"), "Flask", differences
            )
            new_body = mask_ignored(
                new["body"], ignored, recorded.get("body"), "New", differences
            )
            if not json_equal(flask_recorded_body, recorded_body):
                differences.append(
                    "Flask body differs from recorded: "
                    f"recorded={preview(recorded_body)} flask={preview(flask_recorded_body)}"
                )
            if not json_equal(new_recorded_body, recorded_body):
                differences.append(
                    "body differs from recorded: "
                    f"recorded={preview(recorded_body)} new={preview(new_recorded_body)}"
                )
            if not json_equal(new_body, flask_body):
                differences.append(
                    "body differs: "
                    f"flask={preview(flask_body)} new={preview(new_body)}"
                )
    elif mimetype == "text/csv":
        recorded_csv = recorded.get("body")
        if flask["raw_text"] != recorded_csv:
            differences.append(
                "Flask CSV body differs from recorded: "
                f"recorded={preview(recorded_csv)} flask={preview(flask['raw_text'])}"
            )
        if new["raw_text"] != recorded_csv:
            differences.append(
                "CSV body differs from recorded: "
                f"recorded={preview(recorded_csv)} new={preview(new['raw_text'])}"
            )
        if new["raw_text"] != flask["raw_text"]:
            differences.append(
                f"CSV body differs: flask={preview(flask['raw_text'])} new={preview(new['raw_text'])}"
            )

    if differences:
        return "difference", {"details": differences, "flask": flask, "new": new}
    return None, {}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--flask-url", default=os.environ.get("FLASK_URL", "http://127.0.0.1:5057"))
    parser.add_argument("--new-url", default=os.environ.get("NEW_URL", "http://127.0.0.1:5055"))
    parser.add_argument("--fixtures", default=str(DEFAULT_FIXTURES))
    args = parser.parse_args()

    flask_url = args.flask_url.rstrip("/")
    new_url = args.new_url.rstrip("/")
    fixtures_dir = Path(args.fixtures)
    files = sorted(fixtures_dir.glob("*.json"))
    if not files:
        raise SystemExit(f"No fixture files found in {fixtures_dir}")

    replayable = 0
    skipped = 0
    matching = 0
    blocked = 0
    missing_endpoints: list[str] = []
    other_differences: list[tuple[str, str, list[str]]] = []
    blocked_cases: list[tuple[str, str, list[str]]] = []

    for fixture_path in files:
        fixture = json.loads(fixture_path.read_text(encoding="utf-8"))
        endpoint = fixture["endpoint"]
        endpoint_differences: list[tuple[str, list[str]]] = []
        endpoint_missing_only = True
        for case in fixture.get("cases", []):
            if case.get("parity", True) is False:
                skipped += 1
                continue
            replayable += 1
            kind, info = compare_case(flask_url, new_url, case)
            if kind is None:
                matching += 1
            elif kind == "missing":
                endpoint_differences.append((case["name"], info["details"]))
            elif kind == "blocked":
                blocked += 1
                blocked_cases.append((endpoint, case["name"], info["details"]))
            else:
                endpoint_missing_only = False
                endpoint_differences.append((case["name"], info["details"]))

        if endpoint_differences:
            if endpoint_missing_only:
                missing_endpoints.append(endpoint)
            else:
                for case_name, details in endpoint_differences:
                    other_differences.append((endpoint, case_name, details))

    print("Response parity comparison")
    print(f"  Flask:  {flask_url}")
    print(f"  New:    {new_url}")
    print(
        f"  Cases:  {replayable} replayable, {skipped} skipped by design, "
        f"{blocked} blocked by setup"
    )
    print()

    if missing_endpoints:
        print(f"Missing operations on the new server ({len(missing_endpoints)}):")
        for endpoint in missing_endpoints:
            print(f"  {endpoint}")
    else:
        print("Missing operations on the new server (0)")

    if other_differences:
        print(f"\nOther response differences ({len(other_differences)}):")
        for endpoint, case_name, details in other_differences:
            print(f"  {endpoint} [{case_name}]")
            for detail in details:
                print(f"    - {detail}")
    else:
        print("\nOther response differences (0)")

    if blocked_cases:
        print(f"\nBlocked cases ({len(blocked_cases)}):")
        for endpoint, case_name, details in blocked_cases:
            print(f"  {endpoint} [{case_name}]")
            for detail in details:
                print(f"    - {detail}")
    else:
        print("\nBlocked cases (0)")

    differing = replayable - matching - blocked
    print(
        f"\nSummary: {matching} matching, {differing} differing, {blocked} blocked "
        f"({len(missing_endpoints)} missing operations)."
    )
    return 1 if differing or blocked else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except RuntimeError as error:
        print(f"Error: {error}", file=sys.stderr)
        sys.exit(2)
