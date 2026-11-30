package com.ledgerlens.extraction;

import com.ledgerlens.ai.AiClientException;
import com.ledgerlens.ai.AiExtractionRequest;
import com.ledgerlens.ai.AiExtractionResponse;
import com.ledgerlens.ai.InvoiceExtractionClient;
import com.ledgerlens.document.DocumentProcessingException;
import com.ledgerlens.document.DocumentStorageService;
import com.ledgerlens.document.ExtractedDocument;
import com.ledgerlens.document.PdfDocumentService;
import com.ledgerlens.document.PageImageRenderer;
import com.ledgerlens.document.RenderedPageImage;
import java.nio.file.Path;
import java.util.List;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class InvoiceExtractionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(InvoiceExtractionOrchestrator.class);

    private final InvoiceExtractionService extractionService;
    private final DocumentStorageService storageService;
    private final PdfDocumentService pdfDocumentService;
    private final InvoiceExtractionClient aiClient;
    private final ExtractionResultValidator resultValidator;
    private final PageImageRenderer pageImageRenderer;

    public InvoiceExtractionOrchestrator(
            InvoiceExtractionService extractionService,
            DocumentStorageService storageService,
            PdfDocumentService pdfDocumentService,
            InvoiceExtractionClient aiClient,
            ExtractionResultValidator resultValidator,
            PageImageRenderer pageImageRenderer
    ) {
        this.pageImageRenderer = pageImageRenderer;
        this.extractionService = extractionService;
        this.storageService = storageService;
        this.pdfDocumentService = pdfDocumentService;
        this.aiClient = aiClient;
        this.resultValidator = resultValidator;
    }

    @Async("invoiceExtractionExecutor")
    public void processAsync(Long invoiceId, Long runId, String storageKey) {
        processSync(invoiceId, runId, storageKey);
    }

    public void processSync(Long invoiceId, Long runId, String storageKey) {
        if (!extractionService.tryStartProcessingRun(invoiceId, runId)) {
            log.info("Skipping duplicate processing for invoiceId={} runId={}", invoiceId, runId);
            return;
        }

        Instant startedAt = Instant.now();
        String rawAiResponse = null;
        Path pdfPath = null;

        try {
            pdfPath = storageService.resolvePath(storageKey);

            extractionService.updateStage(runId, "PDF_TEXT_EXTRACTION", 30);
            ExtractedDocument extractedDoc = pdfDocumentService.extractDocument(invoiceId, pdfPath);

            // Scanned pages are rendered (bounded) and sent to the vision model; only these page images leave the
            // server, never the file or its path. Throws DocumentProcessingException when a render limit is exceeded.
            List<RenderedPageImage> pageImages = pageImageRenderer.render(pdfPath, extractedDoc.imageOnlyPageNumbers());

            extractionService.updateStage(runId, "AI_FIELD_EXTRACTION", 65);
            AiExtractionResponse aiResponse = aiClient.extractInvoice(
                    new AiExtractionRequest(invoiceId, extractedDoc.toPromptTextWithPageBoundaries(), extractedDoc.pageCount(), pageImages)
            );
            rawAiResponse = aiResponse.rawResponseJson();

            extractionService.updateStage(runId, "EXTRACTION_VALIDATION", 85);
            ParsedExtractionResult parsed = resultValidator.validateAndParse(rawAiResponse, extractedDoc);

            extractionService.updateStage(runId, "DATABASE_PERSISTENCE", 95);
            extractionService.persistSuccess(invoiceId, runId, aiResponse, parsed, startedAt);

            log.info("Extraction completed for invoiceId={} runId={}", invoiceId, runId);
        } catch (DocumentProcessingException ex) {
            log.warn("Document processing failed for invoiceId={} runId={} code={}: {}",
                    invoiceId, runId, ex.getErrorCode(), ex.getMessage());
            extractionService.persistFailure(invoiceId, runId, ex.getErrorCode(), ex.getMessage(), rawAiResponse, startedAt);
        } catch (AiClientException ex) {
            log.warn("AI extraction failed for invoiceId={} runId={} code={}: {}",
                    invoiceId, runId, ex.getErrorCode(), ex.getMessage());
            extractionService.persistFailure(invoiceId, runId, ex.getErrorCode(), ex.getMessage(), rawAiResponse, startedAt);
        } catch (Exception ex) {
            log.error("Unexpected extraction failure for invoiceId={} runId={}", invoiceId, runId, ex);
            extractionService.persistFailure(invoiceId, runId, "EXTRACTION_UNEXPECTED_ERROR",
                    "Unexpected error during invoice extraction", rawAiResponse, startedAt);
        } finally {
            storageService.releaseResolvedPath(pdfPath);
        }
    }
}
