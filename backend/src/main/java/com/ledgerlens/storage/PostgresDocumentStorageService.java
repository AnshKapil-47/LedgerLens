package com.ledgerlens.storage;

import com.ledgerlens.document.DocumentStorageService;
import com.ledgerlens.entity.StoredDocument;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.repository.StoredDocumentRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL-backed PDF storage for ephemeral cloud hosts (e.g. Render free tier).
 * Activated when app.storage.mode=database.
 */
@Service
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "database")
public class PostgresDocumentStorageService implements DocumentStorageService {

    private final StoredDocumentRepository repository;

    public PostgresDocumentStorageService(StoredDocumentRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public String storePdf(byte[] content) {
        LocalDate today = LocalDate.now();
        String storageKey = String.format("%d/%02d/%s.pdf", today.getYear(), today.getMonthValue(), UUID.randomUUID());
        repository.save(new StoredDocument(storageKey, content));
        return storageKey;
    }

    @Override
    @Transactional(readOnly = true)
    public Path resolvePath(String storageKey) {
        StoredDocument doc = repository.findById(storageKey)
                .orElseThrow(() -> new ApplicationException("DOCUMENT_NOT_FOUND",
                        "Stored invoice document was not found", HttpStatus.NOT_FOUND));
        try {
            Path tempFile = Files.createTempFile("ledgerlens-db-pdf-", ".pdf");
            Files.write(tempFile, doc.getContent());
            return tempFile;
        } catch (IOException ex) {
            throw new ApplicationException("STORAGE_ERROR",
                    "Failed to materialize stored PDF for extraction", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public void releaseResolvedPath(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Best-effort temp cleanup
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadAsResource(String storageKey) {
        StoredDocument doc = repository.findById(storageKey)
                .orElseThrow(() -> new ApplicationException("DOCUMENT_NOT_FOUND",
                        "Stored invoice document was not found", HttpStatus.NOT_FOUND));
        return new ByteArrayResource(doc.getContent());
    }
}
