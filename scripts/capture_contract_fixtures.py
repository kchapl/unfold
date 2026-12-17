#!/usr/bin/env python3
"""Capture request/response fixtures from the reference Flask app.

Each endpoint gets at least one recorded request/response pair, plus its error
shapes (unauthorised, validation, not found, and so on). The fixtures are
deterministic: the script runs Flask in TEST_MODE against MockStorage, seeds
state through the API, and substitutes canned provider answers where a provider
would otherwise be called.

Run it with the reference checkout's virtualenv:

    .reference/book-lamp/.venv/bin/python scripts/capture_contract_fixtures.py
"""

from __future__ import annotations

import contextlib
import io
import json
import os
import re
import sys
import tempfile
from pathlib import Path
from typing import Any

from contract_common import normalize_csrf_cookie
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = ROOT / ".reference" / "book-lamp"
FIXTURES = ROOT / "contract" / "fixtures"


def configure_environment() -> None:
    os.environ.update(
        {
            "TEST_MODE": "1",
            "FLASK_DEBUG": "True",
            "SECRET_KEY": "test-secret-key",
            "GOOGLE_CLIENT_ID": "dummy-client-id",
            "TEST_ALLOWED_EMAIL": "user@example.com",
            "APP_VERSION": "dev",
        }
    )
    os.environ.pop("LLM_API_KEY", None)
    os.environ.pop("GOOGLE_BOOKS_API_KEY", None)


configure_environment()
if str(REFERENCE) not in sys.path:
    sys.path.insert(0, str(REFERENCE))

from book_lamp.app import app  # noqa: E402
from book_lamp.services.job_queue import Job, JobStatus  # noqa: E402

app.config["TESTING"] = True


# ---------------------------------------------------------------------------
# Request helpers
# ---------------------------------------------------------------------------


def request(method: str, path: str, **extra: Any) -> dict[str, Any]:
    entry: dict[str, Any] = {"method": method, "path": path}
    entry.update({key: value for key, value in extra.items() if value is not None})
    return entry


def get(path: str, **extra: Any) -> dict[str, Any]:
    return request("GET", path, **extra)


def post(path: str, **extra: Any) -> dict[str, Any]:
    return request("POST", path, **extra)


def reset() -> dict[str, Any]:
    return post("/test/reset")


def connect() -> dict[str, Any]:
    return get("/test/connect")


BASELINE = [reset(), connect()]

BOOK_PIRANESI = {
    "isbn": "9781635575637",
    "title": "Piranesi",
    "author": "Susanna Clarke",
    "publisher": "Bloomsbury Publishing",
    "publication_year": 2020,
    "bisac_category": "Fiction / Fantasy",
}
BOOK_DISPOSSESSED = {
    "isbn": "9780060512750",
    "title": "The Dispossessed",
    "author": "Ursula K. Le Guin",
    "publisher": "Harper & Row",
    "publication_year": 1974,
    "bisac_category": "Fiction / Science Fiction",
}
BOOK_FINAL_EMPIRE = {
    "isbn": "9780765311788",
    "title": "The Final Empire",
    "author": "Brandon Sanderson",
    "publisher": "Tor Books",
    "publication_year": 2006,
    "bisac_category": "Fiction / Fantasy",
}

# Book 1 Piranesi: on the Reading List. Book 2 The Dispossessed: one Completed
# Reading, not queued. Book 3 The Final Empire: one open Reading, in a series.
SEED_STEPS = BASELINE + [
    post("/api/books", json=BOOK_PIRANESI),
    post("/api/books", json=BOOK_DISPOSSESSED),
    post("/api/books", json=BOOK_FINAL_EMPIRE),
    post(
        "/api/books/2/readings",
        json={"status": "Completed", "start_date": "2024-03-01", "end_date": "2024-03-20", "rating": 5},
    ),
    post("/api/reading-list/remove/2"),
    post("/api/books/3/readings", json={"status": "In Progress", "start_date": "2024-05-01"}),
    post(
        "/api/books/3/edit",
        json={
            "isbn13": "9780765311788",
            "title": "The Final Empire",
            "author": "Brandon Sanderson",
            "publication_year": 2006,
            "series": "Mistborn",
        },
    ),
]


class FakeJobQueue:
    """A deterministic job queue that never starts a background thread."""

    job = Job(
        id="contract-job-id",
        status=JobStatus.COMPLETED,
        function_name="fill_missing_covers",
        created_at="2024-01-01T00:00:00+00:00",
        started_at="2024-01-01T00:00:01+00:00",
        completed_at="2024-01-01T00:00:02+00:00",
        progress=100,
        result="Done.",
        error=None,
    )

    def submit_job(self, function_name: str, task: Any, *args: Any, **kwargs: Any) -> str:
        return "contract-job-id"

    def get_job(self, job_id: str) -> Job | None:
        return self.job if job_id == "contract-job-id" else None


def fake_queue() -> FakeJobQueue:
    return FakeJobQueue()


@contextlib.contextmanager
def case_context(case: dict[str, Any]):
    with contextlib.ExitStack() as stack:
        patches = case.get("_patches", [])
        for target, replacement in patches:
            stack.enter_context(patch(target, replacement))
        if case.get("_fake_job_queue"):
            for module in ("books", "jobs", "stats"):
                stack.enter_context(patch(f"book_lamp.routes.{module}.get_job_queue", fake_queue))
        if case.get("_unconfigured_google"):
            original = app.config.get("GOOGLE_CLIENT_ID")
            app.config["GOOGLE_CLIENT_ID"] = ""
            try:
                yield
            finally:
                app.config["GOOGLE_CLIENT_ID"] = original
            return
        yield


def send(client: Any, entry: dict[str, Any]) -> Any:
    method = entry["method"].lower()
    kwargs: dict[str, Any] = {}
    if "headers" in entry:
        kwargs["headers"] = entry["headers"]
    if "json" in entry:
        kwargs["json"] = entry["json"]
    if "multipart" in entry:
        multipart = entry["multipart"]
        data: dict[str, Any] = {}
        for name, value in multipart.get("fields", {}).items():
            data[name] = str(value)
        for name, file_spec in multipart.get("files", {}).items():
            data[name] = (io.BytesIO(file_spec["content"].encode("utf-8")), file_spec["filename"])
        kwargs["data"] = data
        kwargs["content_type"] = "multipart/form-data"
    return getattr(client, method)(entry["path"], **kwargs)


def record_response(response: Any) -> dict[str, Any]:
    headers: dict[str, str] = {}
    for header in ("Location", "Content-Disposition", "Cache-Control"):
        value = response.headers.get(header)
        if value is not None:
            headers[header.lower()] = value
    csrf_cookies = [
        normalize_csrf_cookie(value)
        for value in response.headers.getlist("Set-Cookie")
        if value.lower().startswith("csrf_token=")
    ]
    if csrf_cookies:
        headers["set-cookie"] = ", ".join(csrf_cookies)
    mimetype = response.mimetype
    text = response.get_data(as_text=True)
    if mimetype == "application/json":
        body: Any = json.loads(text)
    elif mimetype.startswith("text/") or mimetype == "application/javascript":
        body = text
    else:
        body = None
    return {"status": response.status_code, "mimetype": mimetype, "headers": headers, "body": body}


def public_request(entry: dict[str, Any]) -> dict[str, Any]:
    return {key: value for key, value in entry.items() if not key.startswith("_")}


def capture_case(client: Any, case: dict[str, Any]) -> dict[str, Any]:
    with case_context(case):
        if case.get("_session_user"):
            with client.session_transaction() as session:
                session["user_id"] = "1"
                session["user_email"] = "user@example.com"
                session["user_name"] = "Test Reader"
        recorded_setup: list[dict[str, Any]] = []
        for step in case.get("setup", []):
            setup_response = send(client, step)
            unexpected_redirect = (
                300 <= setup_response.status_code < 400
                and step["path"] not in {"/test/connect", "/test/disconnect"}
            )
            if setup_response.status_code >= 400 or unexpected_redirect:
                raise RuntimeError(
                    f"setup step failed for {case['name']}: {step['method']} {step['path']} "
                    f"returned {setup_response.status_code} {setup_response.get_data(as_text=True)}"
                )
            recorded_setup.append(
                {
                    **public_request(step),
                    "response": {"status": setup_response.status_code},
                }
            )
        response = send(client, case["request"])
        recorded = {
            "name": case["name"],
            "setup": recorded_setup,
            "request": public_request(case["request"]),
            "response": record_response(response),
        }
        if case.get("ignore"):
            recorded["ignore"] = case["ignore"]
        if case.get("environment_fields"):
            recorded["environment_fields"] = case["environment_fields"]
        if case.get("parity") is False:
            recorded["parity"] = False
        if case.get("note"):
            recorded["note"] = case["note"]
        return recorded


def case(
    name: str,
    request_entry: dict[str, Any],
    *,
    setup: list[dict[str, Any]] | None = None,
    ignore: list[str] | None = None,
    environment_fields: list[str] | None = None,
    parity: bool = True,
    note: str | None = None,
    **internal: Any,
) -> dict[str, Any]:
    entry: dict[str, Any] = {
        "name": name,
        "setup": setup or [],
        "request": request_entry,
        "parity": parity,
        "note": note,
    }
    if ignore:
        entry["ignore"] = ignore
    if environment_fields:
        entry["environment_fields"] = environment_fields
    entry.update(internal)
    return entry


def unauthenticated(name: str, request_entry: dict[str, Any]) -> dict[str, Any]:
    return case(name, request_entry, setup=[reset()])


def provider_patches(**replacements: Any) -> list[tuple[str, Any]]:
    return [(f"book_lamp.services.book_lookup.{name}", replacement) for name, replacement in replacements.items()]


# ---------------------------------------------------------------------------
# Canned provider answers
# ---------------------------------------------------------------------------


def raise_lookup_error(*args: Any, **kwargs: Any) -> Any:
    raise RuntimeError("provider unavailable")


def raise_invalid_credential(*args: Any, **kwargs: Any) -> Any:
    raise ValueError("invalid token")


def lookup_sample(isbn: str) -> dict[str, Any]:
    return {
        "title": "Example Book",
        "subtitle": None,
        "authors": ["Jane Doe"],
        "author": "Jane Doe",
        "isbn13": isbn,
        "publish_date": "Sep 08, 2015",
        "publisher": "Example Press",
        "description": "A book from a provider.",
        "thumbnail_url": "https://example.com/thumb.jpg",
        "cover_url": "https://example.com/cover.jpg",
        "bisac_category": "Fiction / General",
        "bisac_main_category": "FICTION",
        "bisac_sub_category": "General",
        "subjects": [{"category": "Fiction / General", "main": "FICTION", "sub": "General"}],
        "language": "eng",
        "page_count": 240,
        "physical_format": "Paperback",
        "edition": None,
    }


def search_sample(title: str, author: str = "", *args: Any, **kwargs: Any) -> list[dict[str, Any]]:
    return [
        {
            "title": "Dune",
            "subtitle": None,
            "author": "Frank Herbert",
            "authors": ["Frank Herbert"],
            "isbn13": "9780441013593",
            "publication_year": 1965,
            "publisher": "Chilton Books",
            "thumbnail_url": "https://example.com/dune.jpg",
            "cover_url": "https://example.com/dune.jpg",
            "description": None,
            "subjects": [],
        },
        {
            "title": "Dune Messiah",
            "subtitle": None,
            "author": "Frank Herbert",
            "authors": ["Frank Herbert"],
            "isbn13": "9780593098233",
            "publication_year": 1969,
            "publisher": "G. P. Putnam's Sons",
            "thumbnail_url": None,
            "cover_url": None,
            "description": None,
            "subjects": [],
        },
    ]


def discover_sample(query: str, *args: Any, **kwargs: Any) -> list[dict[str, Any]]:
    return [
        {
            "title": "Piranesi",
            "author": "Susanna Clarke",
            "authors": ["Susanna Clarke"],
            "isbn13": "9781635575637",
            "publication_year": 2020,
        },
        {
            "title": "The Kraken Wakes",
            "author": "John Wyndham",
            "authors": ["John Wyndham"],
            "isbn13": "9780722180976",
            "publication_year": 1953,
        },
    ]


def unavailable_search(query: str, *args: Any, **kwargs: Any) -> Any:
    from book_lamp.services.book_lookup import BookSearchUnavailable  # noqa: PLC0415

    raise BookSearchUnavailable(f"No book search provider could answer '{query}'")


CSV_CONTENT = (
    "Title,Author,ISBN,Publication Year\r\n"
    "Imported Book,An Author,9780306406157,2020\r\n"
)


# ---------------------------------------------------------------------------
# Endpoint cases
# ---------------------------------------------------------------------------

ENDPOINTS: list[dict[str, Any]] = [
    {
        "endpoint": "GET /api/app-info",
        "cases": [
            case(
                "ok",
                get("/api/app-info"),
                setup=BASELINE,
                environment_fields=["version"],
            ),
        ],
    },
    {
        "endpoint": "GET /api/csrf-token",
        "cases": [
            case("ok", get("/api/csrf-token"), setup=BASELINE, ignore=["csrf_token"]),
        ],
    },
    {
        "endpoint": "GET /api/auth/status",
        "cases": [
            case(
                "unauthorised",
                get("/api/auth/status"),
                setup=[reset()],
                environment_fields=["google_client_id"],
            ),
            case(
                "authorised",
                get("/api/auth/status"),
                setup=BASELINE,
                environment_fields=["google_client_id"],
            ),
        ],
    },
    {
        "endpoint": "POST /api/auth/google",
        "cases": [
            case(
                "missing credential",
                post("/api/auth/google", json={}),
                setup=BASELINE,
            ),
            case(
                "google sign-in not configured",
                post("/api/auth/google", json={"credential": "token"}),
                setup=[],
                parity=False,
                note="The parity run configures GOOGLE_CLIENT_ID so sign-in is enabled.",
                _unconfigured_google=True,
            ),
            case(
                "invalid credential",
                post("/api/auth/google", json={"credential": "bad-token"}),
                setup=BASELINE,
                parity=False,
                note="The parity run uses a configured client ID and cannot verify a canned token.",
                _patches=[("google.oauth2.id_token.verify_oauth2_token", raise_invalid_credential)],
            ),
        ],
    },
    {
        "endpoint": "POST /api/auth/logout",
        "cases": [
            case("ok", post("/api/auth/logout"), setup=BASELINE),
        ],
    },
    {
        "endpoint": "GET /logout",
        "cases": [
            case("redirect", get("/logout"), setup=BASELINE),
        ],
    },
    {
        "endpoint": "GET /api/export/csv",
        "cases": [
            case("ok", get("/api/export/csv"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/export/csv")),
        ],
    },
    {
        "endpoint": "GET /api/books",
        "cases": [
            case("ok", get("/api/books"), setup=SEED_STEPS),
            case(
                "filtered and sorted",
                get("/api/books?status=Completed&sort=title"),
                setup=SEED_STEPS,
            ),
            unauthenticated("not authenticated", get("/api/books")),
        ],
    },
    {
        "endpoint": "POST /api/books",
        "cases": [
            case(
                "manual entry",
                post(
                    "/api/books",
                    json={
                        "isbn": "9780141439600",
                        "title": "A New Book",
                        "author": "Some Author",
                        "publisher": "Example Press",
                        "publication_year": 2024,
                    },
                ),
                setup=BASELINE,
            ),
            case(
                "existing isbn",
                post("/api/books", json={"isbn": "9781635575637"}),
                setup=SEED_STEPS,
            ),
            case(
                "test isbn",
                post("/api/books", json={"isbn": "9780000000000"}),
                setup=BASELINE,
            ),
            case(
                "missing isbn",
                post("/api/books", json={"title": "No ISBN", "author": "Nobody"}),
                setup=BASELINE,
            ),
            case(
                "missing author",
                post("/api/books", json={"isbn": "9780060853984", "title": "Nobody Wrote This"}),
                setup=BASELINE,
            ),
            case(
                "provider has no data",
                post("/api/books", json={"isbn": "9780306406157"}),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider that returns no data.",
                _patches=provider_patches(lookup_book_by_isbn13=lambda isbn: None),
            ),
            case(
                "provider lookup fails",
                post("/api/books", json={"isbn": "9780306406157"}),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider that raises an error.",
                _patches=provider_patches(lookup_book_by_isbn13=raise_lookup_error),
            ),
            case(
                "provider data lacks title or author",
                post("/api/books", json={"isbn": "9780306406157"}),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider answer that has no title or author.",
                _patches=provider_patches(
                    lookup_book_by_isbn13=lambda isbn: {"isbn13": isbn, "title": "", "authors": []}
                ),
            ),
            case(
                "malformed author parts",
                post(
                    "/api/books",
                    json={
                        "isbn": "9780141439600",
                        "title": "A New Book",
                        "author": "Some Author",
                        "author_parts": {"given_names": "Some"},
                    },
                ),
                setup=BASELINE,
            ),
            case(
                "csrf token missing",
                post(
                    "/api/books",
                    json={"isbn": "9780141439600", "title": "A New Book", "author": "Some Author"},
                ),
                setup=BASELINE,
                parity=False,
                note="The TEST_MODE harness bypasses CSRF protection.",
                _patches=[("book_lamp.middleware.csrf.is_test_mode", lambda: False)],
                _session_user=True,
            ),
            unauthenticated(
                "not authenticated",
                post(
                    "/api/books",
                    json={"isbn": "9780141439600", "title": "A New Book", "author": "Some Author"},
                ),
            ),
        ],
    },
    {
        "endpoint": "GET /api/books/{book_id}",
        "cases": [
            case("ok", get("/api/books/2"), setup=SEED_STEPS),
            case("not found", get("/api/books/999"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/books/2")),
        ],
    },
    {
        "endpoint": "POST /api/books/{book_id}/edit",
        "cases": [
            case(
                "ok",
                post(
                    "/api/books/1/edit",
                    json={
                        "isbn13": "9781635575637",
                        "title": "Piranesi",
                        "author": "Susanna Clarke",
                        "publication_year": 2020,
                        "physical_format": "Paperback",
                    },
                ),
                setup=SEED_STEPS,
            ),
            case(
                "missing title and author",
                post("/api/books/1/edit", json={"isbn13": "9781635575637", "title": ""}),
                setup=SEED_STEPS,
            ),
            case(
                "invalid isbn",
                post(
                    "/api/books/1/edit",
                    json={"isbn13": "000", "title": "Piranesi", "author": "Susanna Clarke"},
                ),
                setup=SEED_STEPS,
            ),
            case(
                "missing isbn",
                post(
                    "/api/books/1/edit",
                    json={"title": "Piranesi", "author": "Susanna Clarke"},
                ),
                setup=SEED_STEPS,
            ),
            case(
                "malformed author parts",
                post(
                    "/api/books/1/edit",
                    json={
                        "isbn13": "9781635575637",
                        "title": "Piranesi",
                        "authors": ["Susanna Clarke"],
                        "author_parts": [{"given_names": "Wrong", "family_name": "Name"}],
                    },
                ),
                setup=SEED_STEPS,
            ),
            unauthenticated(
                "not authenticated",
                post(
                    "/api/books/1/edit",
                    json={"isbn13": "9781635575637", "title": "Piranesi", "author": "Susanna Clarke"},
                ),
            ),
        ],
    },
    {
        "endpoint": "POST /api/books/{book_id}/delete",
        "cases": [
            case("ok", post("/api/books/1/delete"), setup=SEED_STEPS),
            case("not found", post("/api/books/999/delete"), setup=SEED_STEPS),
            unauthenticated("not authenticated", post("/api/books/1/delete")),
        ],
    },
    {
        "endpoint": "GET /api/books/search",
        "cases": [
            case("empty query", get("/api/books/search"), setup=SEED_STEPS),
            case("matching book", get("/api/books/search?q=Dispossessed"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/books/search")),
        ],
    },
    {
        "endpoint": "GET /api/books/lookup",
        "cases": [
            case("test isbn", get("/api/books/lookup?isbn=9780000000000"), setup=BASELINE),
            case("missing isbn", get("/api/books/lookup"), setup=BASELINE),
            case(
                "provider answer",
                get("/api/books/lookup?isbn=9780306406157"),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider answer.",
                _patches=provider_patches(lookup_book_by_isbn13=lookup_sample),
            ),
            case(
                "provider failure",
                get("/api/books/lookup?isbn=9780306406157"),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider that raises an error.",
                _patches=provider_patches(lookup_book_by_isbn13=raise_lookup_error),
            ),
            unauthenticated("not authenticated", get("/api/books/lookup?isbn=9780000000000")),
        ],
    },
    {
        "endpoint": "GET /api/books/matches",
        "cases": [
            case("missing title", get("/api/books/matches"), setup=BASELINE),
            case(
                "provider answer",
                get("/api/books/matches?title=Dune&author=Frank+Herbert"),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider answer.",
                _patches=provider_patches(search_books_by_title_author=search_sample),
            ),
            case(
                "provider failure",
                get("/api/books/matches?title=Dune"),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider that raises an error.",
                _patches=provider_patches(search_books_by_title_author=raise_lookup_error),
            ),
            unauthenticated("not authenticated", get("/api/books/matches?title=Dune")),
        ],
    },
    {
        "endpoint": "GET /api/books/discover",
        "cases": [
            case("missing query", get("/api/books/discover"), setup=BASELINE),
            case(
                "provider answer filters owned books",
                get("/api/books/discover?q=Piranesi"),
                setup=SEED_STEPS,
                parity=False,
                note="Recorded with a stubbed provider answer.",
                _patches=provider_patches(search_books=discover_sample),
            ),
            case(
                "providers unavailable",
                get("/api/books/discover?q=Dune"),
                setup=BASELINE,
                parity=False,
                note="Recorded with a stubbed provider outage.",
                _patches=provider_patches(search_books=unavailable_search),
            ),
            unauthenticated("not authenticated", get("/api/books/discover?q=Dune")),
        ],
    },
    {
        "endpoint": "POST /api/books/fetch-covers",
        "cases": [
            case(
                "queued",
                post("/api/books/fetch-covers", json={"book_ids": []}),
                setup=SEED_STEPS,
                ignore=["job_id"],
                parity=False,
                note="Starts a background job whose run calls providers; the route reads the session user id.",
                _fake_job_queue=True,
                _session_user=True,
            ),
            case(
                "book ids not a list",
                post("/api/books/fetch-covers", json={"book_ids": "one"}),
                setup=SEED_STEPS,
            ),
            case(
                "book ids not integers",
                post("/api/books/fetch-covers", json={"book_ids": ["one"]}),
                setup=SEED_STEPS,
            ),
            unauthenticated("not authenticated", post("/api/books/fetch-covers", json={"book_ids": []})),
        ],
    },
    {
        "endpoint": "GET /api/reading-list",
        "cases": [
            case("ok", get("/api/reading-list"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/reading-list")),
        ],
    },
    {
        "endpoint": "POST /api/reading-list/reorder",
        "cases": [
            case(
                "ok",
                post("/api/reading-list/reorder", json={"book_ids": [2, 1]}),
                setup=SEED_STEPS + [post("/api/books", json={"isbn": "9780060512750"})],
            ),
            unauthenticated("not authenticated", post("/api/reading-list/reorder", json={"book_ids": []})),
        ],
    },
    {
        "endpoint": "POST /api/reading-list/remove/{book_id}",
        "cases": [
            case("ok", post("/api/reading-list/remove/1"), setup=SEED_STEPS),
            unauthenticated("not authenticated", post("/api/reading-list/remove/1")),
        ],
    },
    {
        "endpoint": "POST /api/books/{book_id}/readings",
        "cases": [
            case(
                "ok",
                post(
                    "/api/books/1/readings",
                    json={
                        "status": "Completed",
                        "start_date": "2024-06-01",
                        "end_date": "2024-06-10",
                        "rating": 4,
                    },
                ),
                setup=SEED_STEPS,
            ),
            case(
                "missing start date",
                post("/api/books/1/readings", json={"status": "Completed"}),
                setup=SEED_STEPS,
            ),
            case(
                "ended without end date",
                post("/api/books/1/readings", json={"status": "Completed", "start_date": "2024-06-01"}),
                setup=SEED_STEPS,
            ),
            case(
                "rating before completed",
                post(
                    "/api/books/1/readings",
                    json={"status": "In Progress", "start_date": "2024-06-01", "rating": 5},
                ),
                setup=SEED_STEPS,
            ),
            case(
                "overlapping reading",
                post(
                    "/api/books/2/readings",
                    json={
                        "status": "Completed",
                        "start_date": "2024-03-10",
                        "end_date": "2024-03-15",
                    },
                ),
                setup=SEED_STEPS,
            ),
            unauthenticated(
                "not authenticated",
                post("/api/books/1/readings", json={"status": "In Progress", "start_date": "2024-06-01"}),
            ),
        ],
    },
    {
        "endpoint": "POST /api/readings/{reading_id}/edit",
        "cases": [
            case(
                "ok",
                post(
                    "/api/readings/1/edit",
                    json={
                        "status": "Completed",
                        "start_date": "2024-03-01",
                        "end_date": "2024-03-25",
                        "rating": 5,
                    },
                ),
                setup=SEED_STEPS,
            ),
            case(
                "missing fields",
                post("/api/readings/1/edit", json={"status": "Completed"}),
                setup=SEED_STEPS,
            ),
            case(
                "ended without end date",
                post("/api/readings/1/edit", json={"status": "Completed", "start_date": "2024-03-01"}),
                setup=SEED_STEPS,
            ),
            case(
                "rating on abandoned reading",
                post(
                    "/api/readings/1/edit",
                    json={
                        "status": "Abandoned",
                        "start_date": "2024-03-01",
                        "end_date": "2024-03-25",
                        "rating": 4,
                    },
                ),
                setup=SEED_STEPS,
            ),
            case(
                "overlapping reading",
                post(
                    "/api/readings/3/edit",
                    json={
                        "status": "Completed",
                        "start_date": "2024-03-15",
                        "end_date": "2024-04-10",
                    },
                ),
                setup=SEED_STEPS
                + [
                    post(
                        "/api/books/2/readings",
                        json={
                            "status": "Completed",
                            "start_date": "2024-04-01",
                            "end_date": "2024-04-10",
                        },
                    )
                ],
            ),
            unauthenticated(
                "not authenticated",
                post(
                    "/api/readings/1/edit",
                    json={"status": "Completed", "start_date": "2024-03-01", "end_date": "2024-03-25"},
                ),
            ),
        ],
    },
    {
        "endpoint": "POST /api/readings/{reading_id}/delete",
        "cases": [
            case("ok", post("/api/readings/1/delete"), setup=SEED_STEPS),
            case("not found", post("/api/readings/999/delete"), setup=SEED_STEPS),
            unauthenticated("not authenticated", post("/api/readings/1/delete")),
        ],
    },
    {
        "endpoint": "POST /api/books/{book_id}/start-reading",
        "cases": [
            case("ok", post("/api/books/1/start-reading"), setup=SEED_STEPS),
            case(
                "another reading is still open",
                post("/api/books/3/start-reading"),
                setup=SEED_STEPS,
            ),
            unauthenticated("not authenticated", post("/api/books/1/start-reading")),
        ],
    },
    {
        "endpoint": "POST /api/books/{book_id}/add-to-reading-list",
        "cases": [
            case("ok", post("/api/books/2/add-to-reading-list"), setup=SEED_STEPS),
            unauthenticated("not authenticated", post("/api/books/2/add-to-reading-list")),
        ],
    },
    {
        "endpoint": "GET /api/author/{author_slug}",
        "cases": [
            case("ok", get("/api/author/ursula-k-le-guin"), setup=SEED_STEPS),
            case("unknown author", get("/api/author/unknown-author"), setup=BASELINE),
            unauthenticated("not authenticated", get("/api/author/ursula-k-le-guin")),
        ],
    },
    {
        "endpoint": "GET /api/publisher/{publisher_slug_path}",
        "cases": [
            case("ok", get("/api/publisher/harper-&-row"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/publisher/harper-&-row")),
        ],
    },
    {
        "endpoint": "GET /api/series/{series_slug}",
        "cases": [
            case("ok", get("/api/series/Mistborn"), setup=SEED_STEPS),
            case("not found", get("/api/series/The%20Silmarillion"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/series/Mistborn")),
        ],
    },
    {
        "endpoint": "GET /api/history",
        "cases": [
            case("ok", get("/api/history"), setup=SEED_STEPS),
            case("filtered", get("/api/history?status=Completed&sort=title"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/history")),
        ],
    },
    {
        "endpoint": "GET /api/stats",
        "cases": [
            case("redirect", get("/api/stats"), setup=BASELINE),
        ],
    },
    {
        "endpoint": "GET /api/dashboard",
        "cases": [
            case("ok", get("/api/dashboard"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/dashboard")),
        ],
    },
    {
        "endpoint": "GET /stats/backfill-categories",
        "cases": [
            case(
                "queued redirect",
                get("/stats/backfill-categories"),
                setup=SEED_STEPS,
                parity=False,
                note="Starts a background job; the route reads the session user id and the redirect carries a generated job id.",
                _fake_job_queue=True,
                _session_user=True,
            ),
            unauthenticated("not authenticated", get("/stats/backfill-categories")),
        ],
    },
    {
        "endpoint": "POST /api/settings",
        "cases": [
            case("ok", post("/api/settings", json={"theme": "light"}), setup=SEED_STEPS),
            case("no data", post("/api/settings", json={}), setup=SEED_STEPS),
            unauthenticated("not authenticated", post("/api/settings", json={"theme": "light"})),
        ],
    },
    {
        "endpoint": "GET /api/sync/diagnostics",
        "cases": [
            case("unauthenticated", get("/api/sync/diagnostics"), setup=[reset()]),
            case("authorised", get("/api/sync/diagnostics"), setup=BASELINE),
        ],
    },
    {
        "endpoint": "GET /api/recommendations",
        "cases": [
            case("not configured", get("/api/recommendations"), setup=SEED_STEPS),
            unauthenticated("not authenticated", get("/api/recommendations")),
        ],
    },
    {
        "endpoint": "GET /api/jobs/{job_id}",
        "cases": [
            case("not found", get("/api/jobs/missing-job"), setup=BASELINE),
            case(
                "completed job",
                get("/api/jobs/contract-job-id"),
                setup=BASELINE,
                parity=False,
                note="Job state lives in the server process and is created per request.",
                _fake_job_queue=True,
            ),
        ],
    },
    {
        "endpoint": "POST /books/import",
        "cases": [
            case(
                "queued csv import",
                post(
                    "/books/import",
                    headers={"Accept": "application/json"},
                    multipart={
                        "fields": {"fetch_metadata": "false"},
                        "files": {"file": {"filename": "libib.csv", "content": CSV_CONTENT}},
                    },
                ),
                setup=SEED_STEPS,
                ignore=["job_id"],
                parity=False,
                note="Starts a background import job and the response carries a generated job id.",
                _fake_job_queue=True,
            ),
            case(
                "no file part",
                post("/books/import", headers={"Accept": "application/json"}),
                setup=SEED_STEPS,
            ),
            case(
                "no selected file",
                post(
                    "/books/import",
                    headers={"Accept": "application/json"},
                    multipart={
                        "fields": {},
                        "files": {"file": {"filename": "", "content": ""}},
                    },
                ),
                setup=SEED_STEPS,
            ),
            case(
                "not a csv file",
                post(
                    "/books/import",
                    headers={"Accept": "application/json"},
                    multipart={
                        "fields": {},
                        "files": {"file": {"filename": "books.txt", "content": "Title\r\n"}},
                    },
                ),
                setup=SEED_STEPS,
            ),
            unauthenticated(
                "not authenticated",
                post("/books/import", headers={"Accept": "application/json"}),
            ),
        ],
    },
    {
        "endpoint": "POST /test/reset",
        "cases": [
            case("ok", reset(), setup=[]),
        ],
    },
    {
        "endpoint": "GET /test/connect",
        "cases": [
            case("redirect", connect(), setup=[reset()]),
        ],
    },
    {
        "endpoint": "GET /test/disconnect",
        "cases": [
            case("redirect", get("/test/disconnect"), setup=[reset(), connect()]),
        ],
    },
    {
        "endpoint": "GET /connect",
        "cases": [
            case("redirect", get("/connect"), setup=BASELINE),
        ],
    },
]


# ---------------------------------------------------------------------------
# Capture
# ---------------------------------------------------------------------------


def fixture_name(endpoint: str) -> str:
    method, path = endpoint.split(" ", 1)
    slug = re.sub(r"[^a-z0-9]+", "-", f"{method}-{path}".lower()).strip("-")
    return f"{slug}.json"


def main() -> None:
    client = app.test_client()
    FIXTURES.mkdir(parents=True, exist_ok=True)

    total = 0
    parity = 0
    staged: list[Path] = []
    with tempfile.TemporaryDirectory(dir=FIXTURES.parent, prefix=".fixtures-") as temp_dir:
        staging = Path(temp_dir)
        for endpoint in ENDPOINTS:
            recorded_cases = [capture_case(client, case) for case in endpoint["cases"]]
            for recorded in recorded_cases:
                total += 1
                if recorded.get("parity", True):
                    parity += 1
            payload = {"endpoint": endpoint["endpoint"], "cases": recorded_cases}
            path = staging / fixture_name(endpoint["endpoint"])
            path.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
            staged.append(path)

        expected_names = {path.name for path in staged}
        for path in staged:
            path.replace(FIXTURES / path.name)
        for old in FIXTURES.glob("*.json"):
            if old.name not in expected_names:
                old.unlink()

    print(
        f"Wrote {len(ENDPOINTS)} endpoint fixtures with {total} request/response pairs "
        f"({parity} replayable against live servers) to {FIXTURES.relative_to(ROOT)}."
    )


if __name__ == "__main__":
    main()
