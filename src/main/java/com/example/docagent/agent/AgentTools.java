package com.example.docagent.agent;

import java.util.List;
import java.util.Map;

import com.example.docagent.sse.Events;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;

/** Tools the LLM can call. One instance per chat request so steps/citations stream to that request's SSE channel. */
public class AgentTools {

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbc;
    private final Events events;

    public AgentTools(VectorStore vectorStore, JdbcTemplate jdbc, Events events) {
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
        this.events = events;
    }

    @Tool(description = "Semantic search over the content of uploaded documents. Use for any question about what the documents say.")
    public String searchDocuments(@ToolParam(description = "Natural-language search query") String query) {
        events.emit("step", "Searching database for: " + query);
        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder().query(query).topK(5).build());
        events.emit("step", "Extracting context from " + hits.size() + " chunks");

        StringBuilder sb = new StringBuilder();
        int n = 1;
        for (Document d : hits) {
            Map<String, Object> md = d.getMetadata();
            events.emit("source", Map.of(
                    "ref", n,
                    "filename", String.valueOf(md.getOrDefault("filename", "unknown")),
                    "chunkIndex", String.valueOf(md.getOrDefault("chunkIndex", "")),
                    "text", d.getText()));
            sb.append("[").append(n).append("] (").append(md.get("filename")).append(")\n")
              .append(d.getText()).append("\n\n");
            n++;
        }
        return sb.isEmpty() ? "No relevant content found." : sb.toString();
    }

    @Tool(description = "List uploaded documents with metadata (filename, size, chunk count, upload time). Use for questions about which documents exist or document statistics.")
    public List<Map<String, Object>> listDocuments() {
        events.emit("step", "Querying document metadata");
        return jdbc.queryForList("SELECT filename, size_bytes, chunk_count, created_at FROM documents ORDER BY created_at DESC");
    }
}
