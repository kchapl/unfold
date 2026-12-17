#!/usr/bin/env python3
"""Generate contract/openapi.yaml from the reference Flask app.

Flask does not emit OpenAPI directly. This script derives the paths and methods
from Flask's route table, merges them with the request/response schemas written
here, and refuses to run when the route table and the schema table disagree.

Run it with the reference checkout's virtualenv so Flask can be imported:

    .reference/book-lamp/.venv/bin/python scripts/generate_flask_openapi.py
"""

from __future__ import annotations

import os
import re
import sys
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = ROOT / ".reference" / "book-lamp"
OUTPUT = ROOT / "contract" / "openapi.yaml"

REF = "#/components/schemas/"


def ref(name: str) -> dict[str, Any]:
    return {"$ref": REF + name}


def n(type_name: str) -> dict[str, Any]:
    """A JSON Schema 2020-12 nullable scalar."""
    return {"type": [type_name, "null"]}


def arr(items: dict[str, Any]) -> dict[str, Any]:
    return {"type": "array", "items": items}


def obj(properties: dict[str, Any], required: list[str] | None = None, *, additional: bool = False) -> dict[str, Any]:
    schema: dict[str, Any] = {"type": "object", "properties": properties}
    if required:
        schema["required"] = required
    schema["additionalProperties"] = additional
    return schema


def nullable_ref(name: str) -> dict[str, Any]:
    return {"anyOf": [ref(name), {"type": "null"}]}


SUBJECT = obj(
    {"category": n("string"), "main": n("string"), "sub": n("string"), "label": {"type": "string"}},
    additional=True,
)

AUTHOR_PARTS = obj({"given_names": n("string"), "family_name": n("string")})

READING = obj(
    {
        "id": {"type": "integer"},
        "book_id": {"type": "integer"},
        "status": {"type": "string"},
        "start_date": {"type": "string"},
        "end_date": n("string"),
        "rating": {"type": "integer"},
        "created_at": {"type": "string"},
    },
    ["id", "book_id", "status", "start_date", "end_date", "rating", "created_at"],
)

CURRENT_READING = obj(
    {
        "id": {"type": "integer"},
        "status": {"type": "string"},
        "start_date": n("string"),
        "end_date": n("string"),
        "rating": n("integer"),
    },
    additional=True,
)

BOOK = obj(
    {
        "id": {"type": "integer"},
        "isbn13": {"type": "string"},
        "title": {"type": "string"},
        "subtitle": n("string"),
        "author": {"type": "string"},
        "authors": arr({"type": "string"}),
        "publication_year": n("integer"),
        "thumbnail_url": n("string"),
        "created_at": {"type": "string"},
        "publisher": n("string"),
        "description": n("string"),
        "series": n("string"),
        "bisac_category": n("string"),
        "bisac_main_category": n("string"),
        "bisac_sub_category": n("string"),
        "subjects": arr(ref("Subject")),
        "language": n("string"),
        "page_count": n("integer"),
        "physical_format": n("string"),
        "edition": n("string"),
        "cover_url": n("string"),
        "latest_status": n("string"),
        "current_reading": nullable_ref("CurrentReading"),
        "reading_count": {"type": "integer"},
        "readings": arr(ref("Reading")),
        "is_planned": {"type": "boolean"},
        "bisac_category_label": {"type": "string"},
        "physical_format_label": n("string"),
        "publisher_slug": {"type": "string"},
        "in_reading_list": {"type": "boolean"},
        "is_owned": {"type": "boolean"},
    },
    ["id", "isbn13", "title", "author", "authors"],
    additional=True,
)

BOOK_CANDIDATE = obj(
    {
        "isbn13": n("string"),
        "title": n("string"),
        "subtitle": n("string"),
        "author": n("string"),
        "authors": arr({"type": "string"}),
        "publication_year": n("integer"),
        "publish_date": n("string"),
        "publisher": n("string"),
        "description": n("string"),
        "thumbnail_url": n("string"),
        "cover_url": n("string"),
        "bisac_category": n("string"),
        "bisac_main_category": n("string"),
        "bisac_sub_category": n("string"),
        "subjects": arr(ref("Subject")),
        "language": n("string"),
        "page_count": n("integer"),
        "physical_format": n("string"),
        "edition": n("string"),
        "id": n("integer"),
        "is_owned": {"type": "boolean"},
        "in_reading_list": {"type": "boolean"},
    },
    additional=True,
)

HISTORY_ENTRY = obj(
    {
        "id": {"type": "integer"},
        "book_id": {"type": "integer"},
        "status": {"type": "string"},
        "start_date": {"type": "string"},
        "end_date": n("string"),
        "rating": {"type": "integer"},
        "created_at": {"type": "string"},
        "book_title": {"type": "string"},
        "book_title_main": {"type": "string"},
        "book_subtitle": n("string"),
        "book_author": {"type": "string"},
        "book_authors": arr({"type": "string"}),
        "book_thumbnail_url": n("string"),
        "book_cover_url": n("string"),
        "book_publication_year": n("integer"),
        "latest_status": n("string"),
    },
    [
        "id",
        "book_id",
        "status",
        "start_date",
        "end_date",
        "rating",
        "created_at",
        "book_title",
        "book_title_main",
        "book_subtitle",
        "book_author",
        "book_authors",
        "book_thumbnail_url",
        "book_cover_url",
        "book_publication_year",
        "latest_status",
    ],
    additional=True,
)

READING_LIST_BOOK = obj(
    {
        "id": {"type": "integer"},
        "title": {"type": "string"},
        "subtitle": n("string"),
        "author": {"type": "string"},
        "thumbnail_url": n("string"),
        "has_open_reading": {"type": "boolean"},
    },
    ["id", "title", "author", "has_open_reading"],
)

RECOMMENDATION = obj(
    {
        "id": {"type": "integer"},
        "title": {"type": "string"},
        "author": {"type": "string"},
        "isbn13": {"type": "string"},
        "justification": {"type": "string"},
        "created_at": {"type": "string"},
    },
    ["title", "author", "isbn13", "justification"],
    additional=True,
)

JOB = obj(
    {
        "id": {"type": "string"},
        "status": {"type": "string", "enum": ["pending", "running", "completed", "failed"]},
        "function_name": {"type": "string"},
        "created_at": {"type": "string"},
        "started_at": n("string"),
        "completed_at": n("string"),
        "progress": {"type": "integer"},
        "result": n("string"),
        "error": n("string"),
    },
    ["id", "status", "function_name", "created_at", "progress"],
)

COUNT_ITEM = obj({"name": {"type": "string"}, "count": {"type": "integer"}}, ["name", "count"])
LABEL_COUNT_ITEM = obj({"label": {"type": "string"}, "count": {"type": "integer"}}, ["label", "count"])

DASHBOARD_STATS = obj(
    {
        "total_books": {"type": "integer"},
        "total_authors": {"type": "integer"},
        "total_records": {"type": "integer"},
        "avg_rating": {"type": "number"},
        "status_counts": {"type": "object", "additionalProperties": {"type": "integer"}},
        "rating_distribution": arr(arr({"type": "integer"})),
        "top_authors": arr(ref("CountItem")),
        "top_publishers": arr(ref("CountItem")),
        "category_distribution": arr(ref("LabelCountItem")),
        "max_category_count": {"type": "integer"},
        "yearly_counts": arr(arr({})),
        "max_year_count": {"type": "integer"},
        "monthly_counts": arr(
            obj(
                {"index": {"type": "integer"}, "name": {"type": "string"}, "count": {"type": "integer"}},
                ["index", "name", "count"],
            )
        ),
        "max_month_count": {"type": "integer"},
        "total_pages_read": {"type": "integer"},
        "avg_pages_per_book": {"type": "number"},
        "avg_reading_time_days": {"type": "number"},
        "total_reading_days": {"type": "integer"},
        "current_streak": {"type": "integer"},
        "longest_streak": {"type": "integer"},
        "yearly_goal": n("integer"),
        "books_this_year": {"type": "integer"},
        "goal_progress_percent": {"type": "number"},
        "format_distribution": arr(ref("LabelCountItem")),
        "language_distribution": arr(ref("LabelCountItem")),
        "top_series": arr(
            obj(
                {"name": {"type": "string"}, "count": {"type": "integer"}, "books": arr({"type": "string"})},
                ["name", "count", "books"],
            )
        ),
        "category_details": arr(
            obj(
                {
                    "label": {"type": "string"},
                    "count": {"type": "integer"},
                    "subcategories": arr(ref("CountItem")),
                },
                ["label", "count", "subcategories"],
            )
        ),
        "year_comparison": obj(
            {
                "current_year": {"type": "integer"},
                "previous_year": {"type": "integer"},
                "percentage_change": {"type": "number"},
            },
            ["current_year", "previous_year", "percentage_change"],
        ),
        "reading_pace_monthly": {"type": "number"},
        "reading_pace_annualised": {"type": "number"},
        "last_record_date": n("string"),
    },
    [
        "total_books",
        "total_authors",
        "total_records",
        "avg_rating",
        "status_counts",
        "rating_distribution",
        "top_authors",
        "top_publishers",
        "category_distribution",
        "monthly_counts",
        "total_pages_read",
        "avg_pages_per_book",
        "avg_reading_time_days",
        "total_reading_days",
        "current_streak",
        "longest_streak",
        "books_this_year",
        "goal_progress_percent",
        "format_distribution",
        "language_distribution",
        "top_series",
        "category_details",
        "year_comparison",
        "reading_pace_monthly",
        "reading_pace_annualised",
        "last_record_date",
    ],
)

SCHEMAS: dict[str, Any] = {
    "Error": obj({"error": {"type": "string"}}, ["error"]),
    "Success": obj({"success": {"type": "boolean"}}, ["success"]),
    "Ok": obj({"ok": {"type": "boolean"}}, ["ok"]),
    "AppInfo": obj({"version": {"type": "string"}}, ["version"]),
    "CsrfToken": obj({"csrf_token": {"type": "string"}}, ["csrf_token"]),
    "AuthStatus": obj(
        {
            "is_authenticated": {"type": "boolean"},
            "user": {
                "anyOf": [
                    obj(
                        {"id": {"type": "string"}, "email": {"type": "string"}, "name": {"type": "string"}},
                        ["id", "email", "name"],
                    ),
                    {"type": "null"},
                ]
            },
            "google_client_id": {"type": "string"},
        },
        ["is_authenticated", "user", "google_client_id"],
    ),
    "GoogleLoginRequest": obj({"credential": {"type": "string"}}, ["credential"]),
    "SyncDiagnostics": obj({"status": {"type": "string"}, "storage": {"type": "string"}}, ["status", "storage"]),
    "TestResetStatus": obj(
        {"status": {"type": "string"}, "message": {"type": "string"}},
        ["status"],
    ),
    "Subject": SUBJECT,
    "AuthorParts": AUTHOR_PARTS,
    "CurrentReading": CURRENT_READING,
    "Reading": READING,
    "Book": BOOK,
    "BookCandidate": BOOK_CANDIDATE,
    "BookCreateRequest": {
        **obj(
            {
                "isbn": {"type": "string"},
                "title": {"type": "string"},
            "subtitle": n("string"),
            "author": {"type": "string"},
            "authors": arr({"type": "string"}),
            "author_parts": arr({"anyOf": [ref("AuthorParts"), {"type": "null"}]}),
            "publisher": n("string"),
            "publication_year": n("integer"),
            "thumbnail_url": n("string"),
            "cover_url": n("string"),
            "description": n("string"),
            "bisac_category": n("string"),
            "subjects": arr({"anyOf": [ref("Subject"), {"type": "string"}]}),
                "physical_format": n("string"),
            },
            ["isbn"],
            additional=True,
        ),
        "if": {
            "required": ["title"],
            "properties": {"title": {"type": "string", "minLength": 1}},
        },
        "then": {
            "anyOf": [
                {
                    "required": ["author"],
                    "properties": {"author": {"type": "string", "minLength": 1}},
                },
                {
                    "required": ["authors"],
                    "properties": {
                        "authors": {
                            "type": "array",
                            "items": {"type": "string"},
                            "minItems": 1,
                        }
                    },
                },
            ]
        },
    },
    "BookEditRequest": {
        **obj(
            {
                "isbn13": {"type": "string", "minLength": 1, "pattern": "^[0-9]{13}$"},
                "title": {"type": "string", "minLength": 1},
            "subtitle": n("string"),
            "author": {"type": "string"},
            "authors": arr({"type": "string"}),
            "author_parts": arr({"anyOf": [ref("AuthorParts"), {"type": "null"}]}),
            "publication_year": n("integer"),
            "thumbnail_url": n("string"),
            "publisher": n("string"),
            "description": n("string"),
            "series": n("string"),
            "bisac_category": n("string"),
            "physical_format": n("string"),
                "cover_url": n("string"),
            },
            ["isbn13", "title"],
            additional=True,
        ),
        "anyOf": [
            {
                "required": ["author"],
                "properties": {"author": {"type": "string", "minLength": 1}},
            },
            {
                "required": ["authors"],
                "properties": {
                    "authors": {
                        "type": "array",
                        "items": {"type": "string"},
                        "minItems": 1,
                    }
                },
            },
        ],
    },
    "ReadingRequest": {
        **obj(
            {
                "status": {"type": "string"},
                "start_date": {"type": "string"},
                "end_date": n("string"),
                "rating": {"type": "integer"},
            },
            ["status", "start_date"],
        ),
        "allOf": [
            {
                "if": {
                    "properties": {"status": {"enum": ["Completed", "Abandoned"]}},
                    "required": ["status"],
                },
                "then": {
                    "required": ["end_date"],
                    "properties": {
                        "end_date": {"type": "string", "minLength": 1},
                    },
                },
            },
            {
                "if": {
                    "properties": {"rating": {"type": "integer", "minimum": 1}},
                    "required": ["rating"],
                },
                "then": {
                    "required": ["status"],
                    "properties": {"status": {"const": "Completed"}},
                },
            },
        ],
    },
    "ReorderRequest": obj({"book_ids": arr({"type": "integer"})}, ["book_ids"]),
    "SettingsRequest": {
        **obj(
            {"theme": {"type": "string", "enum": ["light", "dark", "system"]}},
            additional=True,
        ),
        "minProperties": 1,
    },
    "FetchCoversRequest": obj({"book_ids": arr({"type": "integer"})}),
    "ImportForm": obj(
        {
            "file": {"type": "string", "format": "binary"},
            "fetch_metadata": {"type": "string"},
        },
        ["file"],
    ),
    "Job": JOB,
    "JobQueued": obj({"job_id": {"type": "string"}}, ["job_id"]),
    "BooksList": obj(
        {
            "books": arr(ref("Book")),
            "sort": {"type": "string"},
            "sort_options": {"type": "object", "additionalProperties": {"type": "string"}},
            "filters": obj(
                {
                    "status": n("string"),
                    "year": n("string"),
                    "month": n("string"),
                    "rating": n("string"),
                    "category": n("string"),
                },
                ["status", "year", "month", "rating", "category"],
            ),
            "categories": arr({"type": "string"}),
        },
        ["books", "sort", "sort_options", "filters", "categories"],
    ),
    "BooksSearch": obj(
        {"books": arr(ref("Book")), "search_query": {"type": "string"}},
        ["books", "search_query"],
    ),
    "BookMatches": obj({"books": arr(ref("BookCandidate"))}, ["books"]),
    "BookDiscover": obj(
        {"books": arr(ref("BookCandidate")), "query": {"type": "string"}},
        ["books", "query"],
    ),
    "ReadingList": obj({"books": arr(ref("ReadingListBook"))}, ["books"]),
    "ReadingListBook": READING_LIST_BOOK,
    "ReadingHistory": obj(
        {
            "history": arr(ref("HistoryEntry")),
            "statuses": arr({"type": "string"}),
            "filters": obj(
                {
                    "status": n("string"),
                    "rating": n("integer"),
                    "year": n("string"),
                    "sort": {"type": "string"},
                },
                ["status", "rating", "year", "sort"],
            ),
        },
        ["history", "statuses", "filters"],
    ),
    "HistoryEntry": HISTORY_ENTRY,
    "AuthorPage": obj(
        {
            "author_name": {"type": "string"},
            "read_books": arr(ref("Book")),
            "reading_list_books": arr(ref("Book")),
            "unread_books": arr(ref("BookCandidate")),
        },
        ["author_name", "read_books", "reading_list_books", "unread_books"],
    ),
    "PublisherPage": obj(
        {"publisher_name": {"type": "string"}, "books": arr(ref("Book"))},
        ["publisher_name", "books"],
    ),
    "SeriesPage": obj(
        {"series_name": {"type": "string"}, "books": arr(ref("Book"))},
        ["series_name", "books"],
    ),
    "DashboardStats": DASHBOARD_STATS,
    "CountItem": COUNT_ITEM,
    "LabelCountItem": LABEL_COUNT_ITEM,
    "Recommendations": obj(
        {"recommendations": arr(ref("Recommendation")), "state": {"type": "string"}},
        ["recommendations", "state"],
    ),
    "Recommendation": RECOMMENDATION,
}


def json_response(
    description: str,
    schema: dict[str, Any],
    headers: dict[str, Any] | None = None,
) -> dict[str, Any]:
    response = {"description": description, "content": {"application/json": {"schema": schema}}}
    if headers is not None:
        response["headers"] = headers
    return response


def redirect_response(description: str, location: str) -> dict[str, Any]:
    return {
        "description": description,
        "headers": {
            "Location": {"required": True, "schema": {"type": "string", "example": location}}
        },
        "content": {"text/html": {"schema": {"type": "string"}}},
    }


def error_response(description: str) -> dict[str, Any]:
    return json_response(description, ref("Error"))


def path_param(name: str, schema: dict[str, Any] | None = None) -> dict[str, Any]:
    return {
        "name": name,
        "in": "path",
        "required": True,
        "schema": schema or {"type": "string"},
    }


def query_param(name: str, schema: dict[str, Any] | None = None, required: bool = False) -> dict[str, Any]:
    return {
        "name": name,
        "in": "query",
        "required": required,
        "schema": schema or {"type": "string"},
    }


CSRF_COOKIE_PARAMETER = {
    "name": "csrf_token",
    "in": "cookie",
    "required": True,
    "description": "The CSRF token set by GET /api/csrf-token.",
    "schema": {"type": "string"},
}

CSRF_HEADER_PARAMETER = {
    "name": "X-CSRF-Token",
    "in": "header",
    "required": True,
    "description": "The CSRF token, matching the csrf_token cookie or session token.",
    "schema": {"type": "string"},
}


def operation(
    *,
    summary: str,
    tag: str,
    auth: bool = False,
    csrf: bool = False,
    parameters: list[dict[str, Any]] | None = None,
    request_body: dict[str, Any] | None = None,
    responses: dict[str, dict[str, Any]],
) -> dict[str, Any]:
    result: dict[str, Any] = {"summary": summary, "tags": [tag]}
    if parameters:
        result["parameters"] = parameters
    if request_body is not None:
        result["requestBody"] = request_body
    result["responses"] = responses
    if auth:
        result["security"] = [{"sessionCookie": []}]
    if csrf:
        result["x-csrf-protected"] = True
        result.setdefault("parameters", [])
        result["parameters"] = result["parameters"] + [
            CSRF_COOKIE_PARAMETER,
            CSRF_HEADER_PARAMETER,
        ]
    return result


AUTH_401 = error_response("The reader is not signed in")
CSRF_403 = error_response("The CSRF token is missing or invalid")
BAD_REQUEST = error_response("The request is invalid")
NOT_FOUND = error_response("The resource was not found")
SERVER_ERROR = error_response("The request failed")

ROUTES: dict[tuple[str, str], dict[str, Any]] = {}


def add(method: str, path: str, spec: dict[str, Any]) -> None:
    key = (method.upper(), path)
    if key in ROUTES:
        raise ValueError(f"Duplicate route {key}")
    ROUTES[key] = spec


# --- app-info and authentication -------------------------------------------

add("GET", "/api/app-info", operation(
    summary="Report the deployed version",
    tag="app-info",
    responses={"200": json_response("The deployed version", ref("AppInfo"))},
))

add("GET", "/api/csrf-token", operation(
    summary="Return the CSRF token and set the csrf_token cookie",
    tag="auth",
    responses={
        "200": json_response(
            "The CSRF token",
            ref("CsrfToken"),
            headers={"Set-Cookie": {"required": True, "schema": {"type": "string"}}},
        )
    },
))

add("GET", "/api/auth/status", operation(
    summary="Return the current sign-in status and Google client ID",
    tag="auth",
    responses={"200": json_response("The sign-in status", ref("AuthStatus"))},
))

add("POST", "/api/auth/google", operation(
    summary="Verify a Google ID token and start a session",
    tag="auth",
    request_body={"required": True, "content": {"application/json": {"schema": ref("GoogleLoginRequest")}}},
    responses={
        "200": json_response("The reader is signed in", ref("Ok")),
        "400": error_response("The credential is missing"),
        "401": error_response("The credential is invalid"),
        "503": error_response("Google sign-in is not configured"),
    },
))

add("POST", "/api/auth/logout", operation(
    summary="Clear the current session",
    tag="auth",
    responses={"200": json_response("The session is cleared", ref("Ok"))},
))

add("GET", "/logout", operation(
    summary="Clear the current session and redirect to the home page",
    tag="auth",
    responses={"302": redirect_response("Redirect to the home page", "/")},
))

# --- Reading, Catalogue and Reading List -----------------------------------

add("GET", "/api/books", operation(
    summary="List the reader's books, sorted and filtered",
    tag="catalogue",
    auth=True,
    parameters=[
        query_param("sort"),
        query_param("status"),
        query_param("year"),
        query_param("month"),
        query_param("rating"),
        query_param("category"),
    ],
    responses={
        "200": json_response("The books and filter values", ref("BooksList")),
        "401": AUTH_401,
    },
))

add("POST", "/api/books", operation(
    summary="Create a book, or add an existing one to the Reading List",
    tag="catalogue",
    auth=True,
    csrf=True,
    request_body={"required": True, "content": {"application/json": {"schema": ref("BookCreateRequest")}}},
    responses={
        "200": json_response("The ISBN was already in the catalogue", ref("Book")),
        "201": json_response("The book was created", ref("Book")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
        "404": error_response("No provider found data for the ISBN"),
        "422": error_response("The provider data had no title or author"),
        "500": SERVER_ERROR,
        "502": error_response("The ISBN lookup failed"),
    },
))

add("GET", "/api/books/{book_id}", operation(
    summary="Return one book with its readings and placard links",
    tag="catalogue",
    auth=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    responses={
        "200": json_response("The book", ref("Book")),
        "401": AUTH_401,
        "404": NOT_FOUND,
    },
))

add("POST", "/api/books/{book_id}/edit", operation(
    summary="Edit a book's details",
    tag="catalogue",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    request_body={"required": True, "content": {"application/json": {"schema": ref("BookEditRequest")}}},
    responses={
        "200": json_response("The book was updated", ref("Success")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
        "500": SERVER_ERROR,
    },
))

add("POST", "/api/books/{book_id}/delete", operation(
    summary="Delete a book",
    tag="catalogue",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    responses={
        "200": json_response("The book was deleted", ref("Success")),
        "401": AUTH_401,
        "403": CSRF_403,
        "404": NOT_FOUND,
    },
))

add("GET", "/api/books/search", operation(
    summary="Search the reader's books",
    tag="catalogue",
    auth=True,
    parameters=[query_param("q")],
    responses={
        "200": json_response("The matching books", ref("BooksSearch")),
        "401": AUTH_401,
        "500": SERVER_ERROR,
    },
))

add("GET", "/api/books/lookup", operation(
    summary="Look up a book by ISBN without storing it",
    tag="discovery",
    auth=True,
    parameters=[query_param("isbn", required=True)],
    responses={
        "200": json_response("The provider's data", ref("BookCandidate")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "502": error_response("The lookup failed"),
    },
))

add("GET", "/api/books/matches", operation(
    summary="Find candidate editions by title and author",
    tag="discovery",
    auth=True,
    parameters=[query_param("title", required=True), query_param("author")],
    responses={
        "200": json_response("The matching editions", ref("BookMatches")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "502": error_response("The lookup failed"),
    },
))

add("GET", "/api/books/discover", operation(
    summary="Find books not already in the catalogue",
    tag="discovery",
    auth=True,
    parameters=[query_param("q", required=True)],
    responses={
        "200": json_response("The candidate books", ref("BookDiscover")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "502": error_response("Book search is unavailable or failed"),
    },
))

add("POST", "/api/books/fetch-covers", operation(
    summary="Queue a job that fills in missing covers",
    tag="housekeeping",
    auth=True,
    csrf=True,
    request_body={"required": False, "content": {"application/json": {"schema": ref("FetchCoversRequest")}}},
    responses={
        "200": json_response("The queued job", ref("JobQueued")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
    },
))

add("GET", "/api/export/csv", operation(
    summary="Export the catalogue, readings and Reading List as CSV",
    tag="housekeeping",
    auth=True,
    responses={
        "200": {
            "description": "UTF-8 CSV with a byte-order mark",
            "headers": {
                "Content-Disposition": {"schema": {"type": "string"}},
                "Cache-Control": {"schema": {"type": "string"}},
            },
            "content": {"text/csv": {"schema": {"type": "string"}}},
        },
        "401": AUTH_401,
    },
))

add("GET", "/api/reading-list", operation(
    summary="Return the Reading List in order",
    tag="reading-list",
    auth=True,
    responses={
        "200": json_response("The Reading List", ref("ReadingList")),
        "401": AUTH_401,
    },
))

add("POST", "/api/reading-list/reorder", operation(
    summary="Reorder the Reading List",
    tag="reading-list",
    auth=True,
    csrf=True,
    request_body={"required": True, "content": {"application/json": {"schema": ref("ReorderRequest")}}},
    responses={
        "200": json_response("The Reading List was reordered", ref("Success")),
        "401": AUTH_401,
        "403": CSRF_403,
    },
))

add("POST", "/api/reading-list/remove/{book_id}", operation(
    summary="Remove a book from the Reading List",
    tag="reading-list",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    responses={
        "200": json_response("The book was removed", ref("Success")),
        "401": AUTH_401,
        "403": CSRF_403,
    },
))

add("POST", "/api/books/{book_id}/readings", operation(
    summary="Record a Reading of a book",
    tag="readings",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    request_body={"required": True, "content": {"application/json": {"schema": ref("ReadingRequest")}}},
    responses={
        "201": json_response("The Reading was recorded", ref("Reading")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
        "500": SERVER_ERROR,
    },
))

add("POST", "/api/readings/{reading_id}/edit", operation(
    summary="Edit a Reading",
    tag="readings",
    auth=True,
    csrf=True,
    parameters=[path_param("reading_id", {"type": "integer"})],
    request_body={"required": True, "content": {"application/json": {"schema": ref("ReadingRequest")}}},
    responses={
        "200": json_response("The Reading was updated", ref("Success")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
        "500": SERVER_ERROR,
    },
))

add("POST", "/api/readings/{reading_id}/delete", operation(
    summary="Delete a Reading",
    tag="readings",
    auth=True,
    csrf=True,
    parameters=[path_param("reading_id", {"type": "integer"})],
    responses={
        "200": json_response("The Reading was deleted", ref("Success")),
        "401": AUTH_401,
        "403": CSRF_403,
        "404": NOT_FOUND,
        "500": SERVER_ERROR,
    },
))

add("POST", "/api/books/{book_id}/start-reading", operation(
    summary="Move a book from the Reading List into an In Progress Reading",
    tag="readings",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    responses={
        "200": json_response("The Reading was started", ref("Success")),
        "400": BAD_REQUEST,
        "401": AUTH_401,
        "403": CSRF_403,
        "500": SERVER_ERROR,
    },
))

add("POST", "/api/books/{book_id}/add-to-reading-list", operation(
    summary="Add a book to the Reading List",
    tag="reading-list",
    auth=True,
    csrf=True,
    parameters=[path_param("book_id", {"type": "integer"})],
    responses={
        "200": json_response("The book was added", ref("Success")),
        "401": AUTH_401,
        "403": CSRF_403,
        "500": SERVER_ERROR,
    },
))

# --- Derived pages ----------------------------------------------------------

add("GET", "/api/author/{author_slug}", operation(
    summary="Return an author's books",
    tag="pages",
    auth=True,
    parameters=[path_param("author_slug")],
    responses={
        "200": json_response("The author page", ref("AuthorPage")),
        "401": AUTH_401,
    },
))

add("GET", "/api/publisher/{publisher_slug_path}", operation(
    summary="Return a publisher's books",
    tag="pages",
    auth=True,
    parameters=[path_param("publisher_slug_path")],
    responses={
        "200": json_response("The publisher page", ref("PublisherPage")),
        "401": AUTH_401,
    },
))

add("GET", "/api/series/{series_slug}", operation(
    summary="Return the books in a series, in reading order",
    tag="pages",
    auth=True,
    parameters=[path_param("series_slug")],
    responses={
        "200": json_response("The series page", ref("SeriesPage")),
        "401": AUTH_401,
        "404": error_response("Series not found"),
    },
))

# --- History, stats and settings -------------------------------------------

add("GET", "/api/history", operation(
    summary="Return the Reading Log with filters and sorting",
    tag="stats",
    auth=True,
    parameters=[
        query_param("status"),
        query_param("min_rating"),
        query_param("year"),
        query_param("sort"),
    ],
    responses={
        "200": json_response("The Reading Log", ref("ReadingHistory")),
        "401": AUTH_401,
    },
))

add("GET", "/api/stats", operation(
    summary="Redirect the legacy stats path to the dashboard",
    tag="stats",
    responses={"301": redirect_response("Redirect to /api/dashboard", "/api/dashboard")},
))

add("GET", "/api/dashboard", operation(
    summary="Return the dashboard statistics",
    tag="stats",
    auth=True,
    responses={
        "200": json_response("The dashboard statistics", ref("DashboardStats")),
        "401": AUTH_401,
    },
))

add("GET", "/stats/backfill-categories", operation(
    summary="Queue the category backfill and redirect to the dashboard",
    tag="housekeeping",
    auth=True,
    responses={
        "302": redirect_response("Redirect to the dashboard with a job id, or to /unauthorised when not signed in (this path is outside /api/)", "/dashboard?job_id={job_id}"),
    },
))

add("POST", "/api/settings", operation(
    summary="Update reader settings",
    tag="stats",
    auth=True,
    csrf=True,
    request_body={"required": True, "content": {"application/json": {"schema": ref("SettingsRequest")}}},
    responses={
        "200": json_response("The settings were updated", ref("Success")),
        "400": error_response("No data provided"),
        "401": AUTH_401,
        "403": CSRF_403,
    },
))

add("GET", "/api/sync/diagnostics", operation(
    summary="Report storage liveness and sign-in state",
    tag="stats",
    responses={"200": json_response("The diagnostics", ref("SyncDiagnostics"))},
))

add("GET", "/api/recommendations", operation(
    summary="Return book recommendations and why the list is empty",
    tag="recommendations",
    auth=True,
    responses={
        "200": json_response("The recommendations", ref("Recommendations")),
        "401": AUTH_401,
    },
))

# --- Jobs and import --------------------------------------------------------

add("GET", "/api/jobs/{job_id}", operation(
    summary="Return the status of a background job",
    tag="housekeeping",
    parameters=[path_param("job_id")],
    responses={
        "200": json_response("The job", ref("Job")),
        "404": error_response("Job not found"),
    },
))

add("POST", "/books/import", operation(
    summary="Queue a Libib CSV import",
    tag="housekeeping",
    auth=True,
    csrf=True,
    request_body={
        "required": True,
        "content": {"multipart/form-data": {"schema": ref("ImportForm")}},
    },
    responses={
        "202": json_response("The import job was queued for a JSON client", ref("JobQueued")),
        "302": redirect_response("Redirect to the books page with a job id, or to /unauthorised when not signed in (this path is outside /api/)", "/books?job_id={job_id}"),
        "400": BAD_REQUEST,
        "403": CSRF_403,
        "500": error_response("Error starting import."),
    },
))

# --- Harness and legacy redirects ------------------------------------------

add("POST", "/test/reset", operation(
    summary="Reset the test store and sign out the test reader",
    tag="test-harness",
    responses={
        "200": json_response("The store was reset", ref("TestResetStatus")),
        "500": json_response("The reset failed", ref("TestResetStatus")),
    },
))

add("GET", "/test/connect", operation(
    summary="Sign in the test reader on the TEST_MODE harness",
    tag="test-harness",
    responses={"302": redirect_response("Redirect to the home page", "/")},
))

add("GET", "/test/disconnect", operation(
    summary="Sign out the test reader on the TEST_MODE harness",
    tag="test-harness",
    responses={"302": redirect_response("Redirect to the home page", "/")},
))

add("GET", "/connect", operation(
    summary="Redirect the legacy connect path to the home page",
    tag="spa",
    responses={"302": redirect_response("Redirect to the home page", "/")},
))

# Routes served by the SPA shell and static assets, not part of the API.
IGNORED_ROUTES = {
    ("GET", "/"),
    ("GET", "/favicon.ico"),
    ("GET", "/static/{filename}"),
    ("GET", "/{fallback}"),
}

RULE_PARAM = re.compile(r"<(?:(?:int|path|string|float|uuid):)?([^>]+)>")


def flask_routes() -> set[tuple[str, str]]:
    os.environ.setdefault("TEST_MODE", "1")
    os.environ.setdefault("FLASK_DEBUG", "True")
    os.environ.setdefault("SECRET_KEY", "test-secret-key")
    os.environ.setdefault("GOOGLE_CLIENT_ID", "dummy-client-id")
    if str(REFERENCE) not in sys.path:
        sys.path.insert(0, str(REFERENCE))
    from book_lamp.app import app  # noqa: PLC0415

    routes: set[tuple[str, str]] = set()
    for rule in app.url_map.iter_rules():
        path = RULE_PARAM.sub(lambda match: "{" + match.group(1) + "}", rule.rule)
        for method in rule.methods or []:
            if method in {"HEAD", "OPTIONS"}:
                continue
            routes.add((method.upper(), path))
    return routes - IGNORED_ROUTES


def check_routes() -> None:
    actual = flask_routes()
    documented = set(ROUTES)
    missing = sorted(actual - documented)
    stale = sorted(documented - actual)
    if missing or stale:
        lines = ["Flask route table and contract schema table disagree."]
        if missing:
            lines.append("Undocumented Flask routes:")
            lines.extend(f"  {method} {path}" for method, path in missing)
        if stale:
            lines.append("Documented routes that Flask does not serve:")
            lines.extend(f"  {method} {path}" for method, path in stale)
        raise SystemExit("\n".join(lines))


def build_document() -> dict[str, Any]:
    paths: dict[str, dict[str, Any]] = {}
    for (method, path), spec in sorted(ROUTES.items(), key=lambda item: (item[0][1], item[0][0])):
        paths.setdefault(path, {})[method.lower()] = spec
    return {
        "openapi": "3.1.0",
        "info": {
            "title": "unfold API",
            "version": "0.1.0",
            "description": (
                "Contract snapshot of the reference Flask app (book-lamp). "
                "Every /api route, the TEST_MODE harness, and the legacy redirect "
                "endpoints are documented. The SPA shell and static assets are "
                "outside the API contract."
            ),
        },
        "paths": paths,
        "components": {
            "schemas": SCHEMAS,
            "securitySchemes": {
                "sessionCookie": {
                    "type": "apiKey",
                    "in": "cookie",
                    "name": "session",
                }
            },
        },
    }


def main() -> None:
    check_routes()
    document = build_document()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(
        yaml.safe_dump(document, sort_keys=False, allow_unicode=True, width=120),
        encoding="utf-8",
    )
    operations = sum(len(path_item) for path_item in document["paths"].values())
    print(f"Wrote {OUTPUT.relative_to(ROOT)} with {operations} operations and {len(SCHEMAS)} schemas.")


if __name__ == "__main__":
    main()
