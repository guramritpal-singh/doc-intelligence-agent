package com.example.docagent.controller;

import com.example.docagent.agent.AgentTools;
import com.example.docagent.sse.Events;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@RestController
public class ChatController {

    private static final String SYSTEM = """
            You are a document intelligence assistant. Decide which tool to use:
            - searchDocuments for questions about document content,
            - listDocuments for questions about which documents exist or their metadata.
            Answer only from tool results. Cite sources inline as [1], [2] matching the numbered chunks.
            If the documents do not contain the answer, say so. Respond in Markdown.
            """;

    private final ChatClient chatClient;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ChatController(ChatClient.Builder builder, VectorStore vectorStore, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.chatClient = builder.defaultSystem(SYSTEM).build();
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @GetMapping(value = "/api/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestParam String question) {
        Events events = new Events(mapper);
        events.emit("step", "Thinking...");

        chatClient.prompt()
                .user(question)
                .tools(new AgentTools(vectorStore, jdbc, events))
                .stream()
                .content()
                .subscribeOn(Schedulers.boundedElastic())
                .doOnNext(token -> events.emit("token", token))
                .doOnError(e -> events.emit("error", String.valueOf(e.getMessage())))
                .doFinally(signal -> {
                    events.emit("done", "");
                    events.complete();
                })
                .subscribe(t -> { }, e -> { });

        return events.flux();
    }
}
