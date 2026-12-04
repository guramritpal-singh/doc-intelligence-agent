"""POST /v1/embeddings -> local embedding model. OpenAI-compatible request and response."""
import time

from fastapi import APIRouter, Depends, HTTPException
from fastapi.concurrency import run_in_threadpool

from .. import embeddings, request_log
from .deps import check_auth

router = APIRouter()


@router.post("/v1/embeddings")
async def create_embeddings(body: dict, _: None = Depends(check_auth)) -> dict:
    inputs = body.get("input")
    if isinstance(inputs, str):
        inputs = [inputs]
    if not inputs:
        raise HTTPException(400, "'input' must be a string or a non-empty list of strings")
    if not isinstance(inputs[0], str):
        raise HTTPException(400, "Token-array inputs are not supported; send strings")

    started = time.monotonic()
    vectors = await run_in_threadpool(embeddings.embed_texts, inputs)
    model = body.get("model") or embeddings.model_name()
    request_log.record_embeddings(inputs, vectors, int((time.monotonic() - started) * 1000), model)

    n = sum(len(s.split()) for s in inputs)
    return {
        "object": "list",
        "model": model,
        "data": [{"object": "embedding", "index": i, "embedding": v} for i, v in enumerate(vectors)],
        "usage": {"prompt_tokens": n, "total_tokens": n},
    }
