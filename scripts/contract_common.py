"""Helpers shared by the contract capture and comparison scripts."""

from __future__ import annotations


def normalize_csrf_cookie(header: str) -> str:
    value, _, attributes = header.partition(";")
    name, equals, token = value.partition("=")
    if equals and name.strip().lower() == "csrf_token":
        normalized_value = f"{name}=<token>" if token else value
        attrs = sorted(part.strip() for part in attributes.split(";") if part.strip())
        return "; ".join([normalized_value, *attrs])
    return header
