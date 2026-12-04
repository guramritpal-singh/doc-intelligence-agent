# Document Intelligence Agent

Spring Boot (Spring AI) + Next.js + PostgreSQL/pgvector RAG app.

## Layout
This is a monorepo: the backend, frontend and processing service live in this one repo (their earlier commit
histories were imported). `claude-gateway` (the reusable LLM brain) is a separate project outside this repo.

```
docker-compose.yml, docker/init.sql   Postgres 16 + pgvector
doc-intelligence-backend/             Java / Spring Boot  (com.example.docagent)
  config/       WebConfig         CORS for the Next.js origin
  controller/   DocumentController  POST /api/documents/upload, GET /api/documents
                ChatController      GET /api/chat/stream (SSE)
  service/      DocumentService     parse -> clean -> chunk -> embed -> store
  agent/        AgentTools          tools the LLM can call (vector search, list docs)
  sse/          Events              per-request SSE channel (step/token/source/error/done)
  logging/      ExchangeLog + client hooks   log of every call to the gateway and embeddings service
doc-intelligence-frontend/            Next.js (App Router) + Tailwind
  app/          layout + page
  components/   Uploader, Chat, SourceModal
  lib/api.js    every backend call + the SSE reader
doc-intelligence-processing/          Python/FastAPI: local embeddings API (port 4001)
```

## Run
1. Database (WSL, in this folder): `docker compose up -d` (host port 5433; a native Windows Postgres owns 5432)
2. LLM gateway (`D:\Workstation\Projects\claude-gateway`, port 4000): `python -m claude_gateway.app`
3. Processing service (`D:\Workstation\Projects\doc-intelligence-agent\doc-intelligence-processing`, port 4001): `python -m doc_agent_processing.app`
4. Backend: `cd doc-intelligence-backend; mvn spring-boot:run` (port 8080)
5. Frontend: `cd doc-intelligence-frontend; copy .env.local.example .env.local; npm run dev` -> http://localhost:3000

## Two separate AI services
- `claude-gateway` (4000): the LLM brain, chat only. Reusable by any OpenAI-compatible client.
- `doc-intelligence-processing` (4001): local embeddings. Its 384-dim output must match `dimensions: 384` under
  `spring.ai.vectorstore.pgvector` in `application.yml`.

The URLs are set in the backend's `application.yml` (`spring.ai.openai.chat.base-url` and
`spring.ai.openai.embedding.base-url`); no environment variables are needed. Each app runs and restarts on its own.

## AI exchange log (backend)
Every HTTP call the backend makes to the AI services is logged, so you can see exactly what is exchanged:

- File: `doc-intelligence-backend/logs/ai-exchanges.jsonl` (one JSON line per call; rotates at 10 MB, 5 old files; git-ignored).
- Console: a one-line summary per call, e.g. `[claude-gateway] POST /v1/chat/completions -> 200 in 5331 ms`.
- Each record: `target` (`claude-gateway` or `embeddings-service`), `url`, `status`, `duration_ms`, the full `request`
  body, the `response` (streamed chat is re-assembled into `content` / `tool_calls` / `finish_reason`), or an `error`.
  Embedding vectors are replaced by `"<384 floats>"`. The chat requests contain your prompts and document text.
- Settings in `application.yml`: `app.ai-logging.enabled` (default true), `app.ai-logging.dir` (default `logs`),
  `app.ai-logging.max-body-chars` (default 50000; longer bodies are truncated). Rotation lives in `logback-spring.xml`.
- Code: `doc-intelligence-backend/.../logging/` (hooks Spring AI's RestClient and WebClient). Follow it live:
  `Get-Content logsi-exchanges.jsonl -Wait` from the backend folder.

Each service also keeps its own log: `claude-gateway/logs/exchanges.jsonl` and `doc-intelligence-processing/logs/requests.jsonl`.

## Notes / TODO
- Java 17 (spec says 21+). 50-token chunk overlap not implemented (`TokenTextSplitter` has none).
- Hybrid search, human-in-the-loop, auth, observability: not started.
