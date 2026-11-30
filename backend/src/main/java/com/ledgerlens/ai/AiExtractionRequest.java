package com.ledgerlens.ai;

import com.ledgerlens.document.RenderedPageImage;
import java.util.List;

/**
 * @param documentTextWithPages page-delimited text (image-only pages appear as a marker line)
 * @param pageImages            rendered images of scanned pages, in ascending page order; empty for digital PDFs
 */
public record AiExtractionRequest(
        Long invoiceId,
        String documentTextWithPages,
        int pageCount,
        List<RenderedPageImage> pageImages
) {
    public AiExtractionRequest {
        pageImages = pageImages == null ? List.of() : List.copyOf(pageImages);
    }

    public AiExtractionRequest(Long invoiceId, String documentTextWithPages, int pageCount) {
        this(invoiceId, documentTextWithPages, pageCount, List.of());
    }
}
