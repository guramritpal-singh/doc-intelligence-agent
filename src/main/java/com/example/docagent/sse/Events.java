package com.example.docagent.sse;

import java.time.Duration;

import org.springframework.http.codec.ServerSentEvent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/** Per-request SSE channel. Events: step, token, source, error, done. Payloads are JSON. */
public class Events {

    private final Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();
    private final ObjectMapper mapper;

    public Events(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public synchronized void emit(String name, Object payload) {
        try {
            sink.emitNext(ServerSentEvent.<String>builder().event(name).data(mapper.writeValueAsString(payload)).build(),
                    Sinks.EmitFailureHandler.busyLooping(Duration.ofSeconds(1)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public void complete() {
        sink.tryEmitComplete();
    }

    public Flux<ServerSentEvent<String>> flux() {
        return sink.asFlux();
    }
}
