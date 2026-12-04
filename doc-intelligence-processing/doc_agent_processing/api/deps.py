"""Shared route dependencies."""
from __future__ import annotations

import os

from fastapi import Header, HTTPException


def check_auth(authorization: str | None = Header(default=None)) -> None:
    expected = os.environ.get("PROCESSING_API_KEY")
    if expected and authorization != f"Bearer {expected}":
        raise HTTPException(401, "Invalid API key")
