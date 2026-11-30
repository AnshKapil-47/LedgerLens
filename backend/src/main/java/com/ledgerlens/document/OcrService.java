package com.ledgerlens.document;

import java.nio.file.Path;

public interface OcrService {

    String extractTextFromPage(Path pdfPath, int pageNumber);
}
