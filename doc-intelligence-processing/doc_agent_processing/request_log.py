"""Request log: one JSON line per embeddings call in a rotating file. Metadata only (never the vectors).

Env: PROCESSING_LOG on|off (default on), PROCESSING_LOG_DIR (default <repo>/logs), PROCESSING_LOG_MAX_MB (default 10).
Logging must never break a request, so failures are swallowed.
"""
from __future__ import annotations

import json
import logging
import os
import uuid
from datetime import datetime, timezone
from logging.handlers import RotatingFileHandler
from pathlib import Path

_LOG_NAME = "doc_agent_processing.requests"
_configured_path: str | None = None


def enabled() -> bool:
    return os.environ.get("PROCESSING_LOG", "on").lower() not in ("off", "0", "false", "no")


def log_path() -> Path:
    base = Path(os.environ.get("PROCESSING_LOG_DIR") or Path(__file__).resolve().parents[1] / "logs")
    return base / "requests.jsonl"


def _logger() -> logging.Logger:
    global _configured_path
    log = logging.getLogger(_LOG_NAME)
    path = str(log_path())
    if _configured_path != path:
        for h in list(log.handlers):
            log.removeHandler(h)
            h.close()
        log_path().parent.mkdir(parents=True, exist_ok=True)
        handler = RotatingFileHandler(path, encoding="utf-8", backupCount=5,
                                      maxBytes=int(float(os.environ.get("PROCESSING_LOG_MAX_MB", "10")) * 1_048_576))
        handler.setFormatter(logging.Formatter("%(message)s"))
        log.addHandler(handler)
        log.setLevel(logging.INFO)
        log.propagate = False
        _configured_path = path
    return log


def record_embeddings(inputs: list[str], vectors: list, duration_ms: int, model: str) -> None:
    if not enabled():
        return
    try:
        _logger().info(json.dumps({
            "id": uuid.uuid4().hex[:12], "ts": datetime.now(timezone.utc).isoformat(timespec="milliseconds"),
            "endpoint": "/v1/embeddings", "model": model, "n_inputs": len(inputs),
            "total_chars": sum(len(s) for s in inputs), "dims": len(vectors[0]) if vectors else 0,
            "duration_ms": duration_ms, "status": 200, "first_input_preview": inputs[0][:80] if inputs else None,
        }, ensure_ascii=False))
    except Exception:  # noqa: BLE001
        pass
