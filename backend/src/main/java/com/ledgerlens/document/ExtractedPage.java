package com.ledgerlens.document;

import com.ledgerlens.enums.ExtractionMethod;

public record ExtractedPage(
        int pageNumber,
        String extractedText,
        ExtractionMethod extractionMethod,
        PageExtractionStatus extractionStatus
) {
    public enum PageExtractionStatus {
        EXTRACTED,
        OCR_REQUIRED,
        OCR_COMPLETED,
        /** No usable text layer: the page is sent to the vision model as an image. extractedText holds only optional OCR text used for corroboration. */
        IMAGE_ONLY,
        FAILED
    }
}
