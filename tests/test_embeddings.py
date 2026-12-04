import json

import pytest
from fastapi.testclient import TestClient

from doc_agent_processing import embeddings
from doc_agent_processing.app import app


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setattr(embeddings, "embed_texts", lambda texts: [[0.1] * 384 for _ in texts])
    monkeypatch.delenv("PROCESSING_API_KEY", raising=False)
    return TestClient(app)


def test_openai_shape_single_and_batch(client):
    r = client.post("/v1/embeddings", json={"model": "text-embedding-3-small", "input": ["a b", "c"]})
    assert r.status_code == 200
    body = r.json()
    assert body["object"] == "list" and body["model"] == "text-embedding-3-small"
    assert [d["index"] for d in body["data"]] == [0, 1] and len(body["data"][0]["embedding"]) == 384
    assert body["usage"]["total_tokens"] == 3
    assert client.post("/v1/embeddings", json={"input": "one string"}).json()["data"][0]["index"] == 0


@pytest.mark.parametrize("payload", [{}, {"input": []}, {"input": [[1, 2, 3]]}])
def test_bad_input_is_400(client, payload):
    assert client.post("/v1/embeddings", json=payload).status_code == 400


def test_api_key_enforced_when_set(client, monkeypatch):
    monkeypatch.setenv("PROCESSING_API_KEY", "secret")
    assert client.post("/v1/embeddings", json={"input": "x"}).status_code == 401
    ok = client.post("/v1/embeddings", json={"input": "x"}, headers={"Authorization": "Bearer secret"})
    assert ok.status_code == 200


def test_models_lists_embedding_model(client):
    assert client.get("/v1/models").json()["data"][0]["id"] == embeddings.model_name()


def test_log_has_metadata_not_vectors(client, tmp_path):
    client.post("/v1/embeddings", json={"input": ["hello world", "second text"]})
    (line,) = (tmp_path / "logs" / "requests.jsonl").read_text(encoding="utf-8").splitlines()
    rec = json.loads(line)
    assert rec["n_inputs"] == 2 and rec["dims"] == 384 and rec["total_chars"] == 22
    assert "0.1" not in line


def test_log_off(client, tmp_path, monkeypatch):
    monkeypatch.setenv("PROCESSING_LOG", "off")
    client.post("/v1/embeddings", json={"input": "x"})
    assert not (tmp_path / "logs" / "requests.jsonl").exists()


def test_real_model_returns_384_dims(monkeypatch):
    """Uses the real fastembed model (downloads ~130 MB on first run)."""
    monkeypatch.undo()
    from importlib import reload
    reload(embeddings.service)
    out = embeddings.service.embed_texts(["hello world"])
    assert len(out) == 1 and len(out[0]) == 384
