"""fastembed (ONNX Runtime, CPU) embedding model, loaded on first use."""
from __future__ import annotations

import os

_embedder = None


def model_name() -> str:
    return os.environ.get("EMBEDDING_MODEL", "BAAI/bge-small-en-v1.5")


def _model():
    global _embedder
    if _embedder is None:
        from fastembed import TextEmbedding
        _embedder = TextEmbedding(model_name())
    return _embedder


def embed_texts(texts: list[str]) -> list[list[float]]:
    """Blocking; call from a worker thread."""
    return [v.tolist() for v in _model().embed(texts)]
