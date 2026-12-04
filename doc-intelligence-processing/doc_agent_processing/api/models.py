"""GET /v1/models"""
from fastapi import APIRouter, Depends

from .. import embeddings
from .deps import check_auth

router = APIRouter()


@router.get("/v1/models")
async def models(_: None = Depends(check_auth)) -> dict:
    return {"object": "list", "data": [{"id": embeddings.model_name(), "object": "model", "owned_by": "local"}]}
