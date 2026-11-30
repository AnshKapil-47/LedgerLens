package com.ledgerlens.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.pdf")
public class PdfProperties {

    private int minTextCharsPerPage = 40;

    /** Upper bound on glyphs PDFBox may parse per document (memory guard; see PdfTextExtractionService). */
    private int maxGlyphsPerDocument = 400_000;

    public int getMaxGlyphsPerDocument() {
        return maxGlyphsPerDocument;
    }

    public void setMaxGlyphsPerDocument(int maxGlyphsPerDocument) {
        this.maxGlyphsPerDocument = maxGlyphsPerDocument;
    }

    public int getMinTextCharsPerPage() {
        return minTextCharsPerPage;
    }

    public void setMinTextCharsPerPage(int minTextCharsPerPage) {
        this.minTextCharsPerPage = minTextCharsPerPage;
    }
}
