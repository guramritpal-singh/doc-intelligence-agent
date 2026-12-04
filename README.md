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
2. LLM gateway (`D:\Workstation\claude-gateway`, port 4000): `python -m claude_gateway.app`
3. Processing service (`D:\Workstation\doc-agent-processing`, port 4001): `python -m doc_agent_processing.app`
4. Backend: `cd doc-intelligence-backend; mvn spring-boot:run` (port 8080)
5. Frontend: `cd doc-intelligence-frontend; copy .env.local.example .env.local; npm run dev` -> http://localhost:3000

## Two separate AI services
- `claude-gateway` (4000): the LLM brain, chat only. Reusable by any OpenAI-compatible client.
- `doc-agent-processing` (4001): local embeddings. Its 384-dim output must match `dimensions: 384` under
  `spring.ai.vectorstore.pgvector` in `application.yml`.

The URLs are set in the backend's `application.yml` (`spring.ai.openai.chat.base-url` and
`spring.ai.openai.embedding.base-url`); no environment variables are needed. Each app runs and restarts on its own.

## Notes / TODO
- Java 17 (spec says 21+). 50-token chunk overlap not implemented (`TokenTextSplitter` has none).
- Hybrid search, human-in-the-loop, auth, observability: not started.
