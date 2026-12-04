# Architecture and request flow

## Components

| Piece | Port | Role |
|---|---|---|
| Frontend (`doc-intelligence-frontend`, Next.js) | 3000 | UI only. Calls the backend; knows nothing about Claude or the database. |
| Backend (`doc-intelligence-backend`, Spring Boot + Spring AI) | 8080 | Orchestrates everything. The only component that talks to Postgres. |
| LLM gateway (`claude-gateway`, Python/FastAPI) | 4000 | The LLM brain. OpenAI-compatible chat API only; runs the Claude CLI. Reusable by other projects. |
| Processing (`doc-intelligence-processing`, Python/FastAPI) | 4001 | OpenAI-compatible embeddings API, computed locally (fastembed, 384 dims). |
| Claude CLI (`claude -p`) | - | The LLM, on your Claude Code login. Started per request by the gateway. |
| Postgres + pgvector (Docker, in WSL Ubuntu) | 5433 | Stores `vector_store` (chunks + embeddings) and `documents` (metadata). |

```
Browser :3000 --> Backend :8080 --chat-----> Gateway :4000 --> claude -p --> Claude
                      |
                      +--embeddings--> Processing :4001 (local model, 384 dims)
                      |
                      +--> Postgres :5433

The gateway and the processing service are separate apps and are started and stopped independently.
```

## 1. Upload flow

```
Browser --POST /api/documents/upload--> Backend --/v1/embeddings--> Processing :4001
                                           |
                                           +--> Postgres (vector_store, documents)
```

1. `Uploader.jsx` sends the file via `lib/api.js` to `POST /api/documents/upload`.
2. `DocumentController` receives it and calls `DocumentService`.
3. `DocumentService` extracts the text (PDFBox for PDFs), cleans it, and splits it into chunks of about 500 tokens.
4. The backend requests an embedding for each chunk: `POST :4001/v1/embeddings` (doc-intelligence-processing).
5. The processing service computes them locally (no Claude involved) and returns 384 numbers per chunk.
6. The backend stores each chunk with its embedding in `vector_store`, and one row in `documents`.

## 2. Question flow

```
Browser --GET /api/chat/stream?question=...--> Backend <--> Gateway <--> claude -p --> Claude
   ^                                              |  ^
   +-------- SSE: step / source / token ----------+  +-- tool runs against Postgres
```

1. `Chat.jsx` calls `streamChat()` in `lib/api.js`, opening a streaming request to `GET /api/chat/stream`.
2. `ChatController` creates a per-request event channel (`Events`) and sends the question to the model, offering two tools defined in `AgentTools`: `searchDocuments` and `listDocuments`.
3. Spring AI calls the gateway: `POST :4000/v1/chat/completions` (OpenAI format, with the tool list).
4. The gateway turns the messages and tools into one text prompt and runs `claude -p`. The prompt tells Claude to answer either in plain text or with a JSON `{"tool_calls":[...]}` object.
5. If Claude replies with a tool call, the gateway converts it into a real OpenAI `tool_calls` response.
6. Spring AI runs the tool in the backend:
   - `searchDocuments` embeds the query (another `/v1/embeddings` call, to the processing service on :4001), then asks pgvector for the 5 closest chunks.
   - The tool emits `step` events ("Searching database...") and `source` events (the chunks) straight to the browser.
7. Spring AI sends the tool result back to the gateway, which runs `claude -p` again. Claude may call another tool or write the final answer.
8. The answer is forwarded to the browser as `token` events. The UI shows the steps, the Markdown answer and clickable `[1]` citations that open the source chunk.

## SSE events (`/api/chat/stream`)

| Event | Payload | Used for |
|---|---|---|
| `step` | string | Progress lines ("Thinking...", "Searching database for ...") |
| `source` | `{ref, filename, chunkIndex, text}` | Citation chips and the source panel |
| `token` | string | Pieces of the final answer |
| `error` | string | Failures (shown in the chat) |
| `done` | empty | End of stream |

## Why a question takes 15 to 20 seconds

A typical question makes at least two Claude calls (decide to search, then answer), and each call starts a CLI process.
The CLI returns the full reply at once, so the gateway emits it to the backend in word-sized pieces after it arrives
(simulated streaming).

## Where to look in the code

| Concern | File |
|---|---|
| HTTP endpoints | `doc-intelligence-backend/.../controller/` |
| Ingestion pipeline | `.../service/DocumentService.java` |
| LLM tools | `.../agent/AgentTools.java` |
| SSE channel | `.../sse/Events.java` |
| Backend config (gateway URL, processing URL, DB, pgvector) | `src/main/resources/application.yml` |
| Frontend API calls and SSE reader | `doc-intelligence-frontend/lib/api.js` |
| OpenAI to CLI translation, tool emulation | `claude-gateway/claude_gateway/engine/cli/translate.py` |
| Running the CLI | `claude-gateway/claude_gateway/engine/cli/runner.py` |
| Gateway HTTP routes | `claude-gateway/claude_gateway/api/` |
| Embeddings model | `doc-intelligence-processing/doc_agent_processing/embeddings/service.py` |
| Embeddings route | `doc-intelligence-processing/doc_agent_processing/api/embeddings.py` |
