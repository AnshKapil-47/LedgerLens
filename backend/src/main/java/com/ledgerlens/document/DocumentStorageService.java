package com.ledgerlens.document;

import java.nio.file.Path;
import org.springframework.core.io.Resource;

public interface DocumentStorageService {

    String storePdf(byte[] content);

    Path resolvePath(String storageKey);

    default void releaseResolvedPath(Path path) {
        // No-op for local filesystem storage; database storage cleans up temp files.
    }

    Resource loadAsResource(String storageKey);
}
