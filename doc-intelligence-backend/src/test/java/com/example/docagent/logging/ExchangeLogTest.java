package com.example.docagent.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class ExchangeLogTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final ExchangeLog log = new ExchangeLog(mapper, true, 200);

    @Test
    void targetsAreNamedByPath() {
        assertEquals("claude-gateway", ExchangeLog.target(URI.create("http://localhost:4000/v1/chat/completions")));
        assertEquals("embeddings-service", ExchangeLog.target(URI.create("http://localhost:4001/v1/embeddings")));
        assertEquals("localhost:9", ExchangeLog.target(URI.create("http://localhost:9/other")));
    }

    @Test
    void embeddingVectorsAreRedacted() {
        JsonNode body = log.body("{\"data\":[{\"index\":0,\"embedding\":[0.1,0.2,0.3]}]}");
        assertEquals("<3 floats>", body.get("data").get(0).get("embedding").asText());
        assertFalse(body.toString().contains("0.2"));
    }

    @Test
    void longBodiesAreTruncatedAndNonJsonIsKeptAsText() {
        assertTrue(log.body("{\"x\":\"" + "a".repeat(500) + "\"}").asText().contains("truncated"));
        assertEquals("plain text", log.body("plain text").asText());
    }

    @Test
    void streamedChunksAreReassembledEvenWhenSplit() {
        SseAssembler a = new SseAssembler(mapper);
        String c1 = "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n";
        String c2 = "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"c1\",\"function\":{\"name\":\"searchDocuments\",\"arguments\":\"{\\\"q\\\"\"}}]}}]}\n\n";
        String c3 = "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\":1}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\ndata: [DONE]\n\n";
        // split mid-line to prove buffering
        a.feed(c1.substring(0, 20));
        a.feed(c1.substring(20) + c2.substring(0, 30));
        a.feed(c2.substring(30) + c3);
        JsonNode s = a.summary();
        assertEquals("Hello", s.get("content").asText());
        assertEquals("searchDocuments", s.get("tool_calls").get(0).get("name").asText());
        assertEquals("{\"q\":1}", s.get("tool_calls").get(0).get("arguments").asText());
        assertEquals("tool_calls", s.get("finish_reason").asText());
        assertTrue(a.sawData());
    }
}
