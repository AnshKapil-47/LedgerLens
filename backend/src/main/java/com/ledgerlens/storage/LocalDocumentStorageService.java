package com.ledgerlens.storage;

import com.ledgerlens.config.StorageProperties;
import com.ledgerlens.document.DocumentStorageService;
import com.ledgerlens.exception.ApplicationException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "local", matchIfMissing = true)
public class LocalDocumentStorageService implements DocumentStorageService {

    private final Path baseDir;

    public LocalDocumentStorageService(StorageProperties storageProperties) {
        this.baseDir = Paths.get(storageProperties.getBaseDir()).toAbsolutePath().normalize();
    }

    @Override
    public String storePdf(byte[] content) {
        LocalDate today = LocalDate.now();
        String storageKey = String.format("%d/%02d/%s.pdf", today.getYear(), today.getMonthValue(), UUID.randomUUID());
        Path targetPath = resolveSafePath(storageKey);
        Path tempFile = null;

        try {
            Files.createDirectories(targetPath.getParent());
            tempFile = Files.createTempFile(targetPath.getParent(), "upload-", ".tmp");
            Files.write(tempFile, content);
            try {
                Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return storageKey;
        } catch (IOException ex) {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort cleanup of partial upload
                }
            }
            throw new ApplicationException("STORAGE_ERROR", "Failed to store uploaded PDF document", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public Path resolvePath(String storageKey) {
        return resolveSafePath(storageKey);
    }

    @Override
    public Resource loadAsResource(String storageKey) {
        Path path = resolveSafePath(storageKey);
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            throw new ApplicationException("DOCUMENT_NOT_FOUND", "Stored invoice document was not found", HttpStatus.NOT_FOUND);
        }
        return new FileSystemResource(path);
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new ApplicationException("INVALID_STORAGE_KEY", "Storage key must not be empty", HttpStatus.BAD_REQUEST);
        }
        Path resolved = baseDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new ApplicationException("PATH_TRAVERSAL_BLOCKED", "Invalid document storage path", HttpStatus.BAD_REQUEST);
        }
        return resolved;
    }
}
