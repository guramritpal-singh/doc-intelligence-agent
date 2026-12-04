package com.example.docagent.logging;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * Writes one JSON line per HTTP exchange with the AI services (claude-gateway, embeddings service).
 * Lines go to the dedicated logger {@value #FILE_LOGGER} (file configured in logback-spring.xml, logs/ai-exchanges.jsonl);
 * a one-line summary also goes to the normal console log. Embedding vectors are replaced by "&lt;N floats&gt;".
 * Logging never breaks a request: every failure here is swallowed.
 */
@Component
public class ExchangeLog {

    public static final String FILE_LOGGER = "AI_EXCHANGE";
    private static final Logger FILE = LoggerFactory.getLogger(FILE_LOGGER);
    private static final Logger CONSOLE = LoggerFactory.getLogger(ExchangeLog.class);

    private final ObjectMapper mapper;
    private final boolean enabled;
    private final int maxChars;

    public ExchangeLog(ObjectMapper mapper,
                       @Value("${app.ai-logging.enabled:true}") boolean enabled,
                       @Value("${app.ai-logging.max-body-chars:50000}") int maxChars) {
        this.mapper = mapper;
        this.enabled = enabled;
        this.maxChars = maxChars;
    }

    public boolean enabled() {
        return enabled;
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    /** Which service a URL belongs to, by path. */
    static String target(URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (path.contains("/chat/completions")) return "claude-gateway";
        if (path.contains("/embeddings")) return "embeddings-service";
        return uri.getHost() + ":" + uri.getPort();
    }

    /** Parse a body into JSON (so the log stays readable), redact vectors, and cap the size. */
    public JsonNode body(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            JsonNode node = mapper.readTree(raw);
            redactEmbeddings(node);
            String compact = mapper.writeValueAsString(node);
            return compact.length() > maxChars ? truncated(compact) : node;
        } catch (Exception notJson) {
            return raw.length() > maxChars ? truncated(raw) : new TextNode(raw);
        }
    }

    private JsonNode truncated(String s) {
        return new TextNode(s.substring(0, maxChars) + "...[truncated, " + s.length() + " chars total]");
    }

    static void redactEmbeddings(JsonNode root) {
        JsonNode data = root.get("data");
        if (data instanceof ArrayNode items) {
            for (JsonNode item : items) {
                if (item instanceof ObjectNode o && o.get("embedding") instanceof ArrayNode vec) {
                    o.put("embedding", "<" + vec.size() + " floats>");
                }
            }
        }
    }

    public void record(String method, URI uri, String requestBody, int status, long durationMs,
                       JsonNode response, String error) {
        if (!enabled) return;
        try {
            ObjectNode rec = mapper.createObjectNode();
            String target = target(uri);
            rec.put("id", UUID.randomUUID().toString().substring(0, 12));
            rec.put("ts", Instant.now().toString());
            rec.put("target", target);
            rec.put("method", method);
            rec.put("url", uri.toString());
            rec.put("status", status);
            rec.put("duration_ms", durationMs);
            JsonNode req = body(requestBody);
            if (req != null) rec.set("request", req);
            if (response != null) rec.set("response", response);
            if (error != null) rec.put("error", error);
            FILE.info(mapper.writeValueAsString(rec));
            CONSOLE.info("[{}] {} {} -> {} in {} ms{}", target, method, uri.getPath(), status, durationMs,
                    error == null ? "" : " (" + error + ")");
        } catch (Exception ignored) {
            // never break a request because of logging
        }
    }
}
