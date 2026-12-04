package com.example.docagent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point. Packages: config, controller (HTTP), service (ingestion), agent (LLM tools), sse (event stream). */
@SpringBootApplication
public class DocAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(DocAgentApplication.class, args);
    }
}
