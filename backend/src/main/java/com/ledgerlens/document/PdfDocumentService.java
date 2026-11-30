package com.ledgerlens.document;

import com.ledgerlens.config.AiProperties;
import com.ledgerlens.config.OcrProperties;
import com.ledgerlens.document.ExtractedPage.PageExtractionStatus;
import org.springframework.beans.factory.annotation.Autowired;
import com.ledgerlens.enums.ExtractionMethod;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PdfDocumentService {

    private static final Logger log = LoggerFactory.getLogger(PdfDocumentService.class);

    private final PdfTextExtractionService pdfTextExtractionService;
    private final OcrService ocrService;

    private final boolean visionEnabled;
    private final boolean ocrEnabled;

    @Autowired
    public PdfDocumentService(PdfTextExtractionService pdfTextExtractionService, OcrService ocrService,
                              AiProperties aiProperties, OcrProperties ocrProperties) {
        this(pdfTextExtractionService, ocrService, aiProperties.getVision().isEnabled(), ocrProperties.isEnabled());
    }

    /** Legacy behaviour: no vision, OCR mandatory for scanned pages. */
    public PdfDocumentService(PdfTextExtractionService pdfTextExtractionService, OcrService ocrService) {
        this(pdfTextExtractionService, ocrService, false, true);
    }

    public PdfDocumentService(PdfTextExtractionService pdfTextExtractionService, OcrService ocrService,
                              boolean visionEnabled, boolean ocrEnabled) {
        this.pdfTextExtractionService = pdfTextExtractionService;
        this.ocrService = ocrService;
        this.visionEnabled = visionEnabled;
        this.ocrEnabled = ocrEnabled;
    }

    /**
     * Pages without a usable text layer are handled by an explicit, configured strategy:
     * <ul>
     *   <li>vision on: the page becomes IMAGE_ONLY (sent to the vision model as an image). If OCR is also enabled
     *       it runs best-effort purely to corroborate evidence; an OCR failure never fails the document.</li>
     *   <li>vision off, OCR on: Tesseract text is the page text (legacy path; OCR errors fail the document).</li>
     *   <li>both off: the document fails with SCANNED_DOCUMENT_UNSUPPORTED.</li>
     * </ul>
     */
    public ExtractedDocument extractDocument(Long documentId, Path pdfPath) {
        ExtractedDocument embedded = pdfTextExtractionService.extractEmbeddedText(documentId, pdfPath);
        List<ExtractedPage> combinedPages = new ArrayList<>(embedded.pageCount());

        for (ExtractedPage page : embedded.pages()) {
            if (page.extractionStatus() == PageExtractionStatus.OCR_REQUIRED && visionEnabled) {
                String corroborationText = page.extractedText();
                if (ocrEnabled) {
                    try {
                        corroborationText = mergeText(page.extractedText(),
                                ocrService.extractTextFromPage(pdfPath, page.pageNumber()));
                    } catch (DocumentProcessingException ex) {
                        // Optional corroboration only: evidence on this page simply stays unverified.
                        log.warn("Optional OCR corroboration unavailable for documentId={} page={} code={}",
                                documentId, page.pageNumber(), ex.getErrorCode());
                    }
                }
                combinedPages.add(new ExtractedPage(page.pageNumber(), corroborationText == null ? "" : corroborationText,
                        ExtractionMethod.AI_INTERPRETED, PageExtractionStatus.IMAGE_ONLY));
            } else if (page.extractionStatus() == PageExtractionStatus.OCR_REQUIRED && !ocrEnabled) {
                throw new DocumentProcessingException("SCANNED_DOCUMENT_UNSUPPORTED",
                        "Page " + page.pageNumber() + " has no text layer and neither AI vision nor OCR is enabled");
            } else if (page.extractionStatus() == PageExtractionStatus.OCR_REQUIRED) {
                log.info("Running OCR for documentId={} page={}", documentId, page.pageNumber());
                String ocrText = ocrService.extractTextFromPage(pdfPath, page.pageNumber());
                String merged = mergeText(page.extractedText(), ocrText);
                ExtractionMethod method = (page.extractedText() != null && !page.extractedText().isBlank())
                        ? ExtractionMethod.HYBRID
                        : ExtractionMethod.OCR;
                combinedPages.add(new ExtractedPage(page.pageNumber(), merged, method, PageExtractionStatus.OCR_COMPLETED));
            } else {
                combinedPages.add(page);
            }
        }

        return new ExtractedDocument(documentId, embedded.pageCount(), combinedPages);
    }

    private String mergeText(String embeddedText, String ocrText) {
        if (embeddedText == null || embeddedText.isBlank()) {
            return ocrText != null ? ocrText : "";
        }
        if (ocrText == null || ocrText.isBlank()) {
            return embeddedText;
        }
        return embeddedText + "\n" + ocrText;
    }
}
