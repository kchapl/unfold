#!/usr/bin/env python3
"""Send recorded contract requests to Flask and the new server, and diff the bodies.

Each fixture in contract/fixtures/ has a self-contained case: setup requests
that reset and seed state, one request, and the response Flask gave. This
script replays those steps against both servers (each server keeps its own
state) and compares status, redirect Location, and JSON/text bodies.

Cases marked "parity": false use a stubbed provider, a background job, or a
session that the TEST_MODE harness cannot reproduce; they are listed as skipped.

At Step 3 most endpoints are not implemented on the Scala server yet, so the
output is expected to list them as missing.
"""

from __future__ import annotations

import argparse
import http.cookiejar
import json
import os
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from typing import Any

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
        location = response.headers.get("Location")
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
            "headers": {"location": location} if location is not None else {},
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


def strip_ignored(value: Any, ignored: list[str]) -> Any:
    if not ignored or not isinstance(value, dict):
        return value
    result = dict(value)
    for path in ignored:
        parts = path.split(".")
        target: Any = result
        for part in parts[:-1]:
            if isinstance(target, dict) and part in target:
                target = target[part]
            else:
                target = None
                break
        if isinstance(target, dict):
            target.pop(parts[-1], None)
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
    for step in setup:
        flask_client.send(step)
        new_client.send(step)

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
    if new["status"] == 404 and new["mimetype"] != "application/json":
        return "missing", {
            "details": [
                f"status flask={flask['status']} new=404 (not implemented on the new server)"
            ],
            "flask": flask,
            "new": new,
        }
    if new["status"] != expected_status:
        differences.append(f"status flask={flask['status']} new={new['status']}")

    for header in ("location",):
        if header in (recorded.get("headers") or {}) and flask["headers"].get(header) != recorded["headers"].get(header):
            differences.append(
                f"Flask {header} {flask['headers'].get(header)!r} does not match recorded "
                f"{recorded['headers'].get(header)!r}"
            )
        if (recorded.get("headers") or {}).get(header) is not None and new["headers"].get(header) != recorded["headers"].get(header):
            differences.append(
                f"{header} flask={flask['headers'].get(header)!r} new={new['headers'].get(header)!r}"
            )

    mimetype = recorded.get("mimetype", "")
    if mimetype == "application/json":
        if new["mimetype"] != "application/json":
            differences.append(f"content type flask=application/json new={new['mimetype'] or '(none)'}")
        else:
            flask_body = strip_ignored(flask["body"], ignored)
            new_body = strip_ignored(new["body"], ignored)
            if new_body != flask_body:
                differences.append(
                    "body differs: "
                    f"flask={preview(flask_body)} new={preview(new_body)}"
                )
    elif mimetype == "text/csv":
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
    missing_endpoints: list[str] = []
    other_differences: list[tuple[str, str, list[str]]] = []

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
    print(f"  Cases:  {replayable} replayable, {skipped} skipped by design")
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

    differing = replayable - matching
    print(
        f"\nSummary: {matching} matching, {differing} differing "
        f"({len(missing_endpoints)} missing operations)."
    )
    return 1 if differing else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except RuntimeError as error:
        print(f"Error: {error}", file=sys.stderr)
        sys.exit(2)
