"""Doc-agent processing service: OpenAI-compatible embeddings API (runs separately from claude-gateway)."""
from __future__ import annotations

import os

from fastapi import FastAPI

from .api import embeddings, models

app = FastAPI(title="doc-intelligence-processing")
app.include_router(models.router)
app.include_router(embeddings.router)


def main() -> None:
    import uvicorn
    uvicorn.run("doc_agent_processing.app:app", host=os.environ.get("HOST", "127.0.0.1"),
                port=int(os.environ.get("PORT", "4001")))


if __name__ == "__main__":
    main()
