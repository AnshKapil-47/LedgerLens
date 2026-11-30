package com.ledgerlens.document;

import com.ledgerlens.config.PdfProperties;
import com.ledgerlens.document.ExtractedPage.PageExtractionStatus;
import com.ledgerlens.enums.ExtractionMethod;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PdfTextExtractionService {

    private static final Logger log = LoggerFactory.getLogger(PdfTextExtractionService.class);

    private final PdfProperties pdfProperties;

    public PdfTextExtractionService(PdfProperties pdfProperties) {
        this.pdfProperties = pdfProperties;
    }

    /** Thrown from inside PDFBox's content-stream parsing when a document holds more glyphs than allowed. */
    private static final class GlyphLimitExceededException extends RuntimeException {
        GlyphLimitExceededException() {
            super("glyph limit exceeded", null, false, false); // no stack trace: it is thrown inside a hot loop
        }
    }

    /**
     * PDFBox keeps one object per glyph until a page has been fully processed, so a PDF that is small on disk but
     * packed with text (a 12 MB file with ~10 million glyphs drove the JVM from 90 MB to over 3 GB) can exhaust the
     * heap although it passes the size and page-count limits. Counting glyphs as they are emitted aborts the parse
     * early, before that memory is allocated. A normal invoice page has a few thousand glyphs.
     */
    private static final class BoundedTextStripper extends PDFTextStripper {
        private final int maxGlyphs;
        private int glyphs;

        BoundedTextStripper(int maxGlyphs) throws IOException {
            this.maxGlyphs = maxGlyphs;
        }

        @Override
        protected void processTextPosition(TextPosition text) {
            if (++glyphs > maxGlyphs) {
                throw new GlyphLimitExceededException();
            }
            super.processTextPosition(text);
        }
    }

    public ExtractedDocument extractEmbeddedText(Long documentId, Path pdfPath) {
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            if (document.isEncrypted()) {
                throw new DocumentProcessingException("PDF_ENCRYPTED", "Encrypted PDFs cannot be processed");
            }

            int totalPages = document.getNumberOfPages();
            List<ExtractedPage> pages = new ArrayList<>(totalPages);
            PDFTextStripper stripper = new BoundedTextStripper(pdfProperties.getMaxGlyphsPerDocument());

            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                stripper.setStartPage(pageNum);
                stripper.setEndPage(pageNum);
                String text = stripper.getText(document);
                String trimmed = text != null ? text.trim() : "";

                if (trimmed.length() >= pdfProperties.getMinTextCharsPerPage()) {
                    pages.add(new ExtractedPage(pageNum, trimmed, ExtractionMethod.PDF_TEXT, PageExtractionStatus.EXTRACTED));
                } else {
                    pages.add(new ExtractedPage(pageNum, trimmed, ExtractionMethod.UNKNOWN, PageExtractionStatus.OCR_REQUIRED));
                }
            }

            log.info("PDFBox extracted {} pages for documentId={} (ocrRequiredPages={})",
                    totalPages, documentId, pages.stream().filter(p -> p.extractionStatus() == PageExtractionStatus.OCR_REQUIRED).count());
            return new ExtractedDocument(documentId, totalPages, pages);
        } catch (GlyphLimitExceededException ex) {
            log.warn("PDF documentId={} exceeds the glyph limit of {}; extraction aborted", documentId, pdfProperties.getMaxGlyphsPerDocument());
            throw new DocumentProcessingException("PDF_TOO_COMPLEX",
                    "The PDF contains more text than can be processed safely (limit " + pdfProperties.getMaxGlyphsPerDocument() + " characters)");
        } catch (InvalidPasswordException ex) {
            throw new DocumentProcessingException("PDF_ENCRYPTED", "Encrypted PDFs cannot be processed", ex);
        } catch (DocumentProcessingException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new DocumentProcessingException("PDF_EXTRACTION_FAILED", "Failed to read PDF text with PDFBox", ex);
        }
    }
}
