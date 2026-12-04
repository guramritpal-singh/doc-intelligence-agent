package com.example.docagent.logging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StreamUtils;

/**
 * Logs every blocking HTTP call Spring AI makes (embeddings, non-streamed chat). Spring AI builds its RestClient from the
 * RestClient.Builder bean, which Spring Boot configures with all RestClientCustomizer beans, including this one.
 */
@Configuration
public class RestClientLogging {

    @Bean
    RestClientCustomizer aiExchangeRestClientLogging(ExchangeLog log) {
        if (!log.enabled()) return builder -> { };
        // Buffering lets the interceptor read the response body and still hand it on unchanged.
        ClientHttpRequestInterceptor interceptor = (request, body, execution) -> {
            long start = System.nanoTime();
            ClientHttpResponse response;
            try {
                response = execution.execute(request, body);
            } catch (IOException e) {
                log.record(request.getMethod().name(), request.getURI(), new String(body, StandardCharsets.UTF_8),
                        0, (System.nanoTime() - start) / 1_000_000, null, e.toString());
                throw e;
            }
            String responseBody = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
            log.record(request.getMethod().name(), request.getURI(), new String(body, StandardCharsets.UTF_8),
                    response.getStatusCode().value(), (System.nanoTime() - start) / 1_000_000,
                    log.body(responseBody), null);
            return response;
        };
        return builder -> builder
                .requestFactory(new BufferingClientHttpRequestFactory(new JdkClientHttpRequestFactory()))
                .requestInterceptor(interceptor);
    }
}
