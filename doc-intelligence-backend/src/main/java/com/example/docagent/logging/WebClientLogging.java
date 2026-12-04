package com.example.docagent.logging;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.reactivestreams.Publisher;
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.client.reactive.ClientHttpRequest;
import org.springframework.http.client.reactive.ClientHttpRequestDecorator;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;

import com.fasterxml.jackson.databind.JsonNode;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Logs the streamed chat calls Spring AI makes through WebClient: the request body as sent, and the SSE response
 * re-assembled into one record (content / tool_calls / finish_reason / usage).
 */
@Configuration
public class WebClientLogging {

    @Bean
    WebClientCustomizer aiExchangeWebClientLogging(ExchangeLog log) {
        if (!log.enabled()) return builder -> { };
        return builder -> builder.filter(filter(log));
    }

    static ExchangeFilterFunction filter(ExchangeLog log) {
        return (request, next) -> {
            long start = System.nanoTime();
            StringBuffer requestText = new StringBuffer();
            SseAssembler assembler = new SseAssembler(log.mapper());
            StringBuffer rawResponse = new StringBuffer();
            AtomicReference<Integer> status = new AtomicReference<>(0);
            AtomicReference<String> error = new AtomicReference<>();
            URI uri = request.url();
            String method = request.method().name();

            ClientRequest captured = ClientRequest.from(request).body(capturing(request.body(), requestText)).build();
            Runnable write = () -> {
                JsonNode response = assembler.sawData() ? assembler.summary() : log.body(rawResponse.toString());
                log.record(method, uri, requestText.toString(), status.get(),
                        (System.nanoTime() - start) / 1_000_000, response, error.get());
            };

            return next.exchange(captured)
                    .doOnError(e -> {
                        error.set(e.toString());
                        write.run();
                    })
                    .map(response -> {
                        status.set(response.statusCode().value());
                        return response.mutate().body(body -> body
                                .doOnNext(buf -> {
                                    String text = text(buf);
                                    assembler.feed(text);
                                    rawResponse.append(text);
                                })
                                .doOnError(e -> error.set(e.toString()))
                                .doFinally(signal -> write.run())).build();
                    });
        };
    }

    /** Wraps the request body so the bytes written to the wire are also copied into {@code sink}. */
    private static BodyInserter<Object, ClientHttpRequest> capturing(BodyInserter<?, ? super ClientHttpRequest> original,
                                                                     StringBuffer sink) {
        return (out, ctx) -> original.insert(new ClientHttpRequestDecorator(out) {
            @Override
            public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                return super.writeWith(Flux.from(body).doOnNext(b -> sink.append(text(b))));
            }

            @Override
            public Mono<Void> writeAndFlushWith(Publisher<? extends Publisher<? extends DataBuffer>> body) {
                return super.writeAndFlushWith(Flux.from(body).map(p -> Flux.from(p).doOnNext(b -> sink.append(text(b)))));
            }
        }, ctx);
    }

    /** Copy of a buffer's readable bytes as text, leaving the buffer untouched. */
    private static String text(DataBuffer buffer) {
        int position = buffer.readPosition();
        byte[] bytes = new byte[buffer.readableByteCount()];
        buffer.read(bytes);
        buffer.readPosition(position);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
