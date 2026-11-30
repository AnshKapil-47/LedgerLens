package com.ledgerlens.document;

import java.util.List;
import java.util.stream.Collectors;

public record ExtractedDocument(
        Long documentId,
        int pageCount,
        List<ExtractedPage> pages
) {
    public String toPromptTextWithPageBoundaries() {
        return pages.stream()
                .map(p -> p.extractionStatus() == ExtractedPage.PageExtractionStatus.IMAGE_ONLY
                        // Image pages: the model reads the attached image. Any OCR text is kept OUT of the prompt so it
                        // stays an independent source for evidence corroboration.
                        ? "--- PAGE " + p.pageNumber() + " (IMAGE) ---\n[The content of this page is provided as an attached page image.]"
                        : "--- PAGE " + p.pageNumber() + " (" + p.extractionMethod() + ") ---\n"
                        + (p.extractedText() != null ? p.extractedText() : ""))
                .collect(Collectors.joining("\n\n"));
    }

    public java.util.List<Integer> imageOnlyPageNumbers() {
        return pages.stream()
                .filter(p -> p.extractionStatus() == ExtractedPage.PageExtractionStatus.IMAGE_ONLY)
                .map(ExtractedPage::pageNumber)
                .toList();
    }
}
