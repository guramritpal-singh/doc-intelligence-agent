# Document Intelligence Agent

Spring Boot (Spring AI) + Next.js + PostgreSQL/pgvector RAG app.

## Layout
```
docker-compose.yml, docker/init.sql   Postgres 16 + pgvector
doc-intelligence-backend/             Java / Spring Boot  (com.example.docagent)
  config/       WebConfig         CORS for the Next.js origin
  controller/   DocumentController  POST /api/documents/upload, GET /api/documents
                ChatController      GET /api/chat/stream (SSE)
  service/      DocumentService     parse -> clean -> chunk -> embed -> store
  agent/        AgentTools          tools the LLM can call (vector search, list docs)
  sse/          Events              per-request SSE channel (step/token/source/error/done)
doc-intelligence-frontend/            Next.js (App Router) + Tailwind
  app/          layout + page
  components/   Uploader, Chat, SourceModal
  lib/api.js    every backend call + the SSE reader
```

## Run
1. Database (WSL, in this folder): `docker compose up -d` (host port 5433; a native Windows Postgres owns 5432)
2. Backend: `cd doc-intelligence-backend; mvn spring-boot:run` (needs OpenAI-compatible endpoint; see `claude-openai-proxy`)
3. Frontend: `cd doc-intelligence-frontend; copy .env.local.example .env.local; npm run dev` -> http://localhost:3000

## Using Claude instead of OpenAI
Run `D:\Workstation\claude-openai-proxy` (port 4000) and start the backend with:
```powershell
$env:OPENAI_BASE_URL = "http://localhost:4000"; $env:OPENAI_API_KEY = "anything"
```
The proxy serves local 384-dim embeddings, so set `dimensions: 384` under `spring.ai.vectorstore.pgvector`
in `application.yml` (and drop the `pgdata` volume / vector_store table if it was created with 1536).

## Notes / TODO
- Java 17 (spec says 21+). 50-token chunk overlap not implemented (`TokenTextSplitter` has none).
- Hybrid search, human-in-the-loop, auth, observability: not started.
