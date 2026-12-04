# Document Intelligence Agent

Upload PDF or text documents, then ask questions about them in a chat. The app finds the relevant passages, has Claude
write the answer from them, and shows the sources it used. This pattern is called RAG (Retrieval-Augmented Generation).

This repo is a monorepo with three projects plus the database setup. A fourth project, `claude-gateway`, is separate
and lives next to this repo (it is reusable by other apps).

```
Browser :3000 --> Backend :8080 --chat-------> claude-gateway :4000 --> claude -p --> Claude
                       |
                       +--embeddings--------> doc-intelligence-processing :4001 (local model, 384 dims)
                       |
                       +--SQL / vectors-----> Postgres + pgvector :5433
```

Each box is its own app. They start, stop and restart independently. See [ARCHITECTURE.md](ARCHITECTURE.md) for
step-by-step request flows.

---

## The projects

### 1. `doc-intelligence-frontend`: the web UI
**Next.js 15 (App Router), React 19, Tailwind 4.** Port **3000**.

What it does:
- **Uploader:** drag and drop PDF or TXT files, shows upload status and the list of stored documents.
- **Chat:** sends your question, streams back the agent's steps, the Markdown answer and clickable citations.
- **Source panel:** clicking a citation like `[1]` opens the exact document passage that was used.

What it does not do: it has no AI logic and no data. It only calls the backend.

Key files: `app/page.jsx` (layout), `components/` (`Uploader`, `Chat`, `SourceModal`), `lib/api.js` (every backend
call, plus the reader for the streaming events). Backend address: `NEXT_PUBLIC_API_URL` (default `http://localhost:8080`).

### 2. `doc-intelligence-backend`: the orchestrator
**Java 17, Spring Boot 3.4, Spring AI 1.0.** Port **8080**. The only project that talks to the database.

What it does:
- **Ingestion** (`service/DocumentService`): extracts text (PDFBox for PDFs), cleans it, splits it into chunks of about
  500 tokens, gets an embedding for each chunk, and stores chunks plus vectors in Postgres.
- **Chat** (`controller/ChatController`): sends your question to Claude and gives it two tools; streams steps, sources
  and answer tokens to the browser as Server-Sent Events.
- **Tools** (`agent/AgentTools`): `searchDocuments` (semantic search over your chunks) and `listDocuments` (metadata
  from SQL). Claude decides which to call; the backend runs them.
- **Exchange log** (`logging/`): records every HTTP call to the gateway and to the embeddings service.

Endpoints: `POST /api/documents/upload`, `GET /api/documents`, `GET /api/chat/stream?question=...`.

Config is in `src/main/resources/application.yml`: database, the gateway URL (`spring.ai.openai.chat.base-url`),
the embeddings URL (`spring.ai.openai.embedding.base-url`), and the pgvector vector size.

### 3. `doc-intelligence-processing`: the embeddings service
**Python, FastAPI, fastembed (ONNX Runtime, CPU).** Port **4001**.

What it does: turns text into a list of 384 numbers (an embedding) so that texts with similar meaning get similar
numbers. It offers an OpenAI-compatible `POST /v1/embeddings` and `GET /v1/models`, running the local model
`BAAI/bge-small-en-v1.5`. The first run downloads the model (about 130 MB).

What it does not do: it does not search, read the database or call Claude. Text in, numbers out.

It is used twice: when you upload a document (each chunk is embedded) and when you ask a question (the search text is
embedded so it can be compared with the stored chunks).

Key files: `doc_agent_processing/api/embeddings.py` (route and response format), `embeddings/service.py` (the model),
`request_log.py` (log). Details: its own `README.md`.

### 4. `claude-gateway`: the LLM brain (separate repo)
**Python, FastAPI.** Port **4000**. Located at `D:\Workstation\Projects\claude-gateway`, outside this repo.

What it does: an OpenAI-compatible chat API (`POST /v1/chat/completions`, `GET /v1/models`) that is answered by
Claude. In its default CLI mode it runs `claude -p` on your Claude Code login (your subscription, no API key). It can
alternatively use the Anthropic API with a key. Because the CLI has no built-in function calling, the gateway emulates
tool calls through the prompt and turns Claude's JSON reply back into real OpenAI `tool_calls`.

What it does not do: embeddings, documents or databases. Any other project that speaks the OpenAI chat API can use it
by changing one URL. Details: its own `README.md`.

### Database: `docker-compose.yml` and `docker/init.sql`
**PostgreSQL 16 with the pgvector extension**, run in Docker (inside WSL Ubuntu). Reachable from Windows at
`localhost:5433` (database `doc_intelligence`, user `dev`, password `devpassword`; a native Windows Postgres already
uses 5432).

| Table | Holds |
|---|---|
| `vector_store` | each chunk's text, its metadata (filename, chunk number) and its 384-number embedding, with an HNSW index for cosine similarity |
| `documents` | one row per uploaded file (name, size, chunk count, time) |

---

## How a question flows (short version)
1. The browser asks the backend. The backend asks the **gateway**, offering the two tools.
2. Claude replies "call `searchDocuments`" with a search query.
3. The backend sends the query to the **processing service** to get its embedding, then asks **Postgres** for the 5
   closest chunks. Steps and sources stream to the browser.
4. The backend sends the chunks back to the **gateway**; Claude writes the answer with `[1]`-style citations, which
   streams to the browser.

An upload skips Claude: the backend extracts and chunks the file, gets embeddings from the **processing service**
and stores everything in **Postgres**.

---

## Run
Open one terminal per app, in this order. The backend needs the database, the gateway and the processing service up.

1. **Database** (from an Ubuntu terminal, and keep that window open or WSL shuts down and stops Docker):
   ```bash
   cd /mnt/d/Workstation/Projects/doc-intelligence-agent
   docker compose up -d
   ```
2. **Gateway** (log in to Claude Code first with `claude` then `/login`; check with `claude -p "say pong"`):
   ```powershell
   cd D:\Workstation\Projects\claude-gateway
   .\.venv\Scripts\Activate.ps1
   python -m claude_gateway.app
   ```
3. **Processing service:**
   ```powershell
   cd D:\Workstation\Projects\doc-intelligence-agent\doc-intelligence-processing
   .\.venv\Scripts\Activate.ps1
   python -m doc_agent_processing.app
   ```
4. **Backend:**
   ```powershell
   cd D:\Workstation\Projects\doc-intelligence-agent\doc-intelligence-backend
   mvn spring-boot:run
   ```
5. **Frontend** (first time only: `copy .env.local.example .env.local` and `npm install`):
   ```powershell
   cd D:\Workstation\Projects\doc-intelligence-agent\doc-intelligence-frontend
   npm run dev
   ```
   Open http://localhost:3000.

### Tests
| Project | Command |
|---|---|
| backend | `mvn test` |
| processing | `.\.venv\Scripts\python.exe -m pytest -q` |
| frontend | `npx next build` |
| gateway | `.\.venv\Scripts\python.exe -m pytest -q` |

---

## Ports and settings at a glance
| Thing | Port | Where it is configured |
|---|---|---|
| Frontend | 3000 | `npm run dev` / `NEXT_PUBLIC_API_URL` for the backend address |
| Backend | 8080 | `application.yml` (`server.port`), CORS allows the frontend origin |
| Gateway | 4000 | env `PORT`; backend finds it via `spring.ai.openai.chat.base-url` |
| Processing | 4001 | env `PORT`; backend finds it via `spring.ai.openai.embedding.base-url` |
| Postgres | 5433 | `docker-compose.yml`; backend finds it via `spring.datasource.url` |

The pgvector vector size (`dimensions: 384` in `application.yml`) must match the embedding model. If you change the
embedding model, change that number, drop the `vector_store` table and upload your documents again.

---

## Logs
Every app keeps a log of what it exchanged, as one JSON line per call (rotating, git-ignored):

| App | File | Contains |
|---|---|---|
| Backend | `doc-intelligence-backend/logs/ai-exchanges.jsonl` | every call to the gateway and the processing service: full request, response (streams re-assembled), status, time; vectors shown as `"<384 floats>"` |
| Gateway | `claude-gateway/logs/exchanges.jsonl` | every chat call, including the exact prompt sent to `claude -p` and Claude's raw reply |
| Processing | `doc-intelligence-processing/logs/requests.jsonl` | embedding call metadata (counts, sizes, timing), never the vectors |

The backend also prints a one-line summary per call to its console, for example
`[claude-gateway] POST /v1/chat/completions -> 200 in 5331 ms`. Follow a log live (from the app's folder):
```powershell
Get-Content logs\ai-exchanges.jsonl -Wait
```
The logs contain your prompts and document text. Backend settings: `app.ai-logging.enabled`, `app.ai-logging.dir`,
`app.ai-logging.max-body-chars` in `application.yml`.

---

## Troubleshooting
| Symptom | Cause and fix |
|---|---|
| Backend: "connection refused" on 5433 | WSL went idle and stopped Docker. Run `docker compose up -d` again in Ubuntu and keep a WSL window open (or set `vmIdleTimeout=-1` in `.wslconfig`). |
| Backend: "password authentication failed" | It is talking to the Windows Postgres on 5432. The app uses 5433. |
| Chat shows "OAuth access token has expired" | The Claude Code login expired. Run `claude`, then `/login`. |
| Uploads or questions fail with a connection error to 4001 | The processing service is not running. |
| Questions fail but uploads work | The gateway (4000) is down or not logged in. |
| Answers take 15 to 20 seconds | Normal in CLI mode: each model call starts a `claude` process and a question needs at least two. |

---

## Notes and known gaps
- Java 17 is used (the original spec said 21+). Chunking has no overlap between chunks (`TokenTextSplitter` has none).
- Each search numbers its sources from `[1]`, so a question that triggers two searches can show two different sources
  both labelled `[1]`.
- Uploading the same file twice stores it twice. The chunk insert and the `documents` row are not one transaction.
- Streaming is real between the backend and the browser, but in CLI mode the gateway only has the whole reply at once,
  so answer text appears after Claude finishes each call. Steps and sources appear earlier.
- Not built yet: hybrid search, human-in-the-loop approval, authentication, observability dashboards.
