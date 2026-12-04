package com.example.docagent.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Ingestion pipeline: parse -> clean -> chunk -> embed + store in pgvector, plus metadata row. */
@Service
public class DocumentService {

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbc;
    // ~500 tokens per chunk. TokenTextSplitter has no overlap option; see README for the overlap TODO.
    private final TokenTextSplitter splitter = new TokenTextSplitter(500, 350, 5, 10000, true);

    public DocumentService(VectorStore vectorStore, JdbcTemplate jdbc) {
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
    }

    public Map<String, Object> ingest(MultipartFile file) throws IOException {
        String filename = file.getOriginalFilename() == null ? "unnamed" : file.getOriginalFilename();
        String text = extractText(filename, file.getBytes());
        if (text.isBlank()) {
            throw new IllegalArgumentException("No extractable text in " + filename);
        }

        UUID docId = UUID.randomUUID();
        Document source = new Document(text, Map.of("documentId", docId.toString(), "filename", filename));
        List<Document> chunks = splitter.apply(List.of(source));
        for (int i = 0; i < chunks.size(); i++) {
            chunks.get(i).getMetadata().put("chunkIndex", i);
        }
        vectorStore.add(chunks);

        jdbc.update("INSERT INTO documents(id, filename, content_type, size_bytes, chunk_count) VALUES (?,?,?,?,?)",
                docId, filename, file.getContentType(), file.getSize(), chunks.size());

        return Map.of("id", docId.toString(), "filename", filename, "chunks", chunks.size());
    }

    public List<Map<String, Object>> list() {
        return jdbc.queryForList(
                "SELECT id, filename, content_type, size_bytes, chunk_count, created_at FROM documents ORDER BY created_at DESC");
    }

    private String extractText(String filename, byte[] bytes) throws IOException {
        String raw;
        if (filename.toLowerCase().endsWith(".pdf")) {
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                raw = new PDFTextStripper().getText(pdf);
            }
        } else if (filename.toLowerCase().endsWith(".txt")) {
            raw = new String(bytes, StandardCharsets.UTF_8);
        } else {
            throw new IllegalArgumentException("Only PDF and TXT files are supported");
        }
        return raw.replace("\r", "").replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
    }
}
