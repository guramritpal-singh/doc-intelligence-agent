package com.example.docagent.logging;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Re-assembles a streamed chat completion (SSE "data: {chunk}" lines) into one response record. */
public class SseAssembler {

    private final ObjectMapper mapper;
    private final StringBuilder buffer = new StringBuilder();
    private final StringBuilder content = new StringBuilder();
    private final Map<Integer, String[]> tools = new TreeMap<>(); // index -> {id, name, arguments}
    private String finish;
    private JsonNode usage;
    private JsonNode error;
    private boolean sawData;

    public SseAssembler(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public boolean sawData() {
        return sawData;
    }

    public void feed(String text) {
        buffer.append(text);
        int idx;
        while ((idx = indexOfBlankLine()) >= 0) {
            String block = buffer.substring(0, idx);
            buffer.delete(0, idx).delete(0, buffer.indexOf("\n\n") == 0 ? 2 : (buffer.indexOf("\r\n\r\n") == 0 ? 4 : 0));
            for (String line : block.split("\\r?\\n")) {
                if (line.startsWith("data:")) consume(line.substring(5).trim());
            }
        }
    }

    private int indexOfBlankLine() {
        int a = buffer.indexOf("\n\n");
        int b = buffer.indexOf("\r\n\r\n");
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    private void consume(String payload) {
        if (payload.isEmpty() || payload.equals("[DONE]")) return;
        try {
            JsonNode obj = mapper.readTree(payload);
            sawData = true;
            if (obj.has("error")) {
                error = obj.get("error");
                return;
            }
            if (obj.hasNonNull("usage")) usage = obj.get("usage");
            for (JsonNode choice : obj.path("choices")) {
                JsonNode delta = choice.path("delta");
                if (delta.hasNonNull("content")) content.append(delta.get("content").asText());
                for (JsonNode tc : delta.path("tool_calls")) {
                    String[] t = tools.computeIfAbsent(tc.path("index").asInt(0), k -> new String[]{null, "", ""});
                    if (tc.hasNonNull("id")) t[0] = tc.get("id").asText();
                    t[1] += tc.path("function").path("name").asText("");
                    t[2] += tc.path("function").path("arguments").asText("");
                }
                if (choice.hasNonNull("finish_reason")) finish = choice.get("finish_reason").asText();
            }
        } catch (Exception ignored) {
            // malformed chunk: skip
        }
    }

    public ObjectNode summary() {
        ObjectNode out = mapper.createObjectNode();
        if (content.length() > 0) out.put("content", content.toString());
        if (!tools.isEmpty()) {
            List<ObjectNode> calls = new ArrayList<>();
            for (String[] t : tools.values()) {
                ObjectNode call = mapper.createObjectNode();
                call.put("id", t[0]);
                call.put("name", t[1]);
                call.put("arguments", t[2]);
                calls.add(call);
            }
            out.set("tool_calls", mapper.valueToTree(calls));
        }
        if (finish != null) out.put("finish_reason", finish);
        if (usage != null) out.set("usage", usage);
        if (error != null) out.set("error", error);
        out.put("streamed", true);
        return out;
    }
}
