"""Local text embeddings. No external service involved."""
from .service import embed_texts, model_name

__all__ = ["embed_texts", "model_name"]
