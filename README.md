# doc-intelligence-processing

Document-processing services for the doc agent, run **separately** from `claude-gateway` (the LLM brain).
Today it serves one OpenAI-compatible API: **local text embeddings**. Default port **4001**.

| Endpoint | Behaviour |
|---|---|
| `POST /v1/embeddings` | OpenAI-format request/response. Computed locally with fastembed (ONNX Runtime, CPU), default model `BAAI/bge-small-en-v1.5` (384 dims). No Claude, no network after the first model download (~130 MB). |
| `GET /v1/models` | Lists the embedding model. |

```
POST /v1/embeddings   {"model": "<ignored>", "input": "text" | ["text", ...]}
200                   {"object":"list","model":...,"data":[{"object":"embedding","index":0,"embedding":[...384 floats...]}],"usage":{...}}
```
Token-array inputs are not supported (strings only). The `model` field in the request is echoed back but the
configured `EMBEDDING_MODEL` is what runs.

## Run
```powershell
cd D:\Workstation\Projects\doc-intelligence-agent\doc-intelligence-processing
.\.venv\Scripts\Activate.ps1
python -m doc_agent_processing.app        # http://127.0.0.1:4001
```
First use downloads the model. Settings (env, see `.env.example`): `EMBEDDING_MODEL`, `HOST`, `PORT`,
`PROCESSING_API_KEY` (optional bearer token), `PROCESSING_LOG`, `PROCESSING_LOG_DIR`, `PROCESSING_LOG_MAX_MB`.

If you change the embedding model, set the backend's pgvector `dimensions` to match, drop `vector_store`, and re-upload.

## Request log
Each call appends one JSON line to `logs/requests.jsonl` (rotating, git-ignored): `id`, `ts`, `endpoint`, `model`,
`n_inputs`, `total_chars`, `dims`, `duration_ms`, `status`, a short preview of the first text. Never the vectors.

## Tests
```powershell
.\.venv\Scripts\python.exe -m pytest -q
```

## Code map
```
doc_agent_processing/
  app.py              FastAPI app, mounts the routers
  api/                HTTP layer: embeddings.py (route + response shape), models.py, deps.py (optional API key)
  embeddings/         service.py: fastembed model, loaded on first use
  request_log.py      JSONL request log
tests/                pytest suite
```
