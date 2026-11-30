package com.ledgerlens.extraction;

import com.ledgerlens.ai.AiExtractionResponse;
import com.ledgerlens.document.DocumentValidationService.ValidatedDocument;
import com.ledgerlens.dto.response.InvoiceDetailsResponse;
import com.ledgerlens.dto.response.InvoiceDetailsResponse.InvoiceLineItemResponse;
import com.ledgerlens.dto.response.InvoiceExtractionResponse;
import com.ledgerlens.dto.response.InvoiceExtractionResponse.ExtractedFieldDto;
import com.ledgerlens.dto.response.InvoiceExtractionResponse.ExtractedItemDto;
import com.ledgerlens.dto.response.ProcessingRunStatusResponse;
import com.ledgerlens.dto.response.UploadInvoiceResponse;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtraction;
import com.ledgerlens.entity.ProcessingRun;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.enums.ExtractionStatus;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.InvoiceProcessingStatus;
import com.ledgerlens.enums.ProcessingRunStatus;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.InvoiceExtractionRepository;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.ProcessingRunRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvoiceExtractionService {

    public static final String EXTRACTOR_VERSION = "phase3-pdfbox-ocr-v1";

    private final InvoiceRepository invoiceRepository;
    private final ProcessingRunRepository processingRunRepository;
    private final InvoiceExtractionRepository extractionRepository;
    private final AuditEventRepository auditEventRepository;
    private final InvoiceExtractionMapper mapper;

    public InvoiceExtractionService(
            InvoiceRepository invoiceRepository,
            ProcessingRunRepository processingRunRepository,
            InvoiceExtractionRepository extractionRepository,
            AuditEventRepository auditEventRepository,
            InvoiceExtractionMapper mapper
    ) {
        this.invoiceRepository = invoiceRepository;
        this.processingRunRepository = processingRunRepository;
        this.extractionRepository = extractionRepository;
        this.auditEventRepository = auditEventRepository;
        this.mapper = mapper;
    }

    @Transactional
    public UploadInvoiceResponse createQueuedUpload(ValidatedDocument doc, String storageKey) {
        Invoice invoice = new Invoice(
                doc.sanitizedFileName(),
                storageKey,
                doc.contentType(),
                doc.fileSizeBytes(),
                doc.sha256()
        );
        invoice.setProcessingStatus(InvoiceProcessingStatus.QUEUED);
        invoice.setDecisionStatus(InvoiceDecisionStatus.PENDING);
        invoice = invoiceRepository.save(invoice);

        ProcessingRun run = new ProcessingRun(invoice, 1, "API_UPLOAD", ProcessingRunStatus.QUEUED);
        run.setCurrentStage("DOCUMENT_STORAGE");
        run.setProgressPercentage(15);
        run = processingRunRepository.save(run);

        auditEventRepository.save(new AuditEvent(
                "INVOICE_UPLOADED",
                "INVOICE",
                invoice.getId(),
                AuditActorType.API_CLIENT,
                "upload-api",
                Map.of("fileName", doc.sanitizedFileName(), "sha256", doc.sha256(), "processingRunId", run.getId())
        ));

        return new UploadInvoiceResponse(invoice.getId(), run.getId(), ProcessingRunStatus.QUEUED.name(),
                "Invoice uploaded successfully");
    }

    @Transactional
    public boolean tryStartProcessingRun(Long invoiceId, Long runId) {
        ProcessingRun run = processingRunRepository.findById(runId)
                .orElseThrow(() -> new ApplicationException("PROCESSING_RUN_NOT_FOUND", "Processing run not found", HttpStatus.NOT_FOUND));

        if (run.getStatus() != ProcessingRunStatus.QUEUED) {
            return false;
        }

        run.setStatus(ProcessingRunStatus.RUNNING);
        run.setStartedAt(Instant.now());
        run.setCurrentStage("PDF_TEXT_EXTRACTION");
        run.setProgressPercentage(30);

        Invoice invoice = run.getInvoice();
        invoice.setProcessingStatus(InvoiceProcessingStatus.IN_PROGRESS);
        return true;
    }

    @Transactional
    public void updateStage(Long runId, String stage, int progressPercentage) {
        processingRunRepository.findById(runId).ifPresent(run -> {
            run.setCurrentStage(stage);
            run.setProgressPercentage(progressPercentage);
        });
    }

    @Transactional
    public void persistSuccess(
            Long invoiceId,
            Long runId,
            AiExtractionResponse aiResponse,
            ParsedExtractionResult parsed,
            Instant startedAt
    ) {
        ProcessingRun run = processingRunRepository.findById(runId)
                .orElseThrow(() -> new ApplicationException("PROCESSING_RUN_NOT_FOUND", "Processing run not found", HttpStatus.NOT_FOUND));
        Invoice invoice = run.getInvoice();

        boolean hasMissingOrUncertain = parsed.fields().stream()
                .anyMatch(f -> f.fieldStatus() == ExtractionFieldStatus.MISSING || f.fieldStatus() == ExtractionFieldStatus.UNCERTAIN);

        InvoiceExtraction extraction = new InvoiceExtraction(
                run,
                hasMissingOrUncertain ? ExtractionStatus.PARTIAL : ExtractionStatus.COMPLETED
        );
        extraction.setAiProvider(aiResponse.provider());
        extraction.setAiModel(aiResponse.model());
        extraction.setExtractorVersion(EXTRACTOR_VERSION);
        extraction.setPromptVersion(aiResponse.promptVersion());
        extraction.setRawAiResponse(aiResponse.rawResponseJson());
        extraction.setStartedAt(startedAt);
        extraction.setCompletedAt(Instant.now());

        mapper.populateExtractionEntities(extraction, parsed);
        extractionRepository.save(extraction);

        mapper.applyCandidateFieldsToInvoice(invoice, parsed);
        invoice.setProcessingStatus(InvoiceProcessingStatus.COMPLETED);

        run.setStatus(ProcessingRunStatus.SUCCEEDED);
        run.setCurrentStage("PROCESSING_COMPLETED");
        run.setProgressPercentage(100);
        run.setCompletedAt(Instant.now());

        auditEventRepository.save(new AuditEvent(
                "INVOICE_EXTRACTION_COMPLETED",
                "INVOICE",
                invoice.getId(),
                AuditActorType.SYSTEM,
                "extraction-orchestrator",
                Map.of("processingRunId", run.getId(), "extractionId", extraction.getId(), "status", extraction.getExtractionStatus().name())
        ));
    }

    @Transactional
    public void persistFailure(
            Long invoiceId,
            Long runId,
            String errorCode,
            String errorMessage,
            String rawAiResponse,
            Instant startedAt
    ) {
        ProcessingRun run = processingRunRepository.findById(runId).orElse(null);
        if (run == null) {
            return;
        }
        Invoice invoice = run.getInvoice();

        InvoiceExtraction extraction = extractionRepository.findByProcessingRunId(runId)
                .orElseGet(() -> new InvoiceExtraction(run, ExtractionStatus.FAILED));
        extraction.setExtractionStatus(ExtractionStatus.FAILED);
        extraction.setExtractorVersion(EXTRACTOR_VERSION);
        extraction.setErrorCode(truncate(errorCode, 64));
        extraction.setErrorMessage(errorMessage);
        if (rawAiResponse != null) {
            extraction.setRawAiResponse(rawAiResponse);
        }
        extraction.setStartedAt(startedAt);
        extraction.setCompletedAt(Instant.now());
        extractionRepository.save(extraction);

        invoice.setProcessingStatus(InvoiceProcessingStatus.FAILED);
        run.setStatus(ProcessingRunStatus.FAILED);
        run.setErrorCode(truncate(errorCode, 64));
        run.setErrorMessage(errorMessage);
        run.setCompletedAt(Instant.now());

        auditEventRepository.save(new AuditEvent(
                "INVOICE_EXTRACTION_FAILED",
                "INVOICE",
                invoice.getId(),
                AuditActorType.SYSTEM,
                "extraction-orchestrator",
                Map.of("processingRunId", run.getId(), "errorCode", errorCode != null ? errorCode : "UNKNOWN")
        ));
    }

    @Transactional(readOnly = true)
    public InvoiceDetailsResponse getInvoiceDetails(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));

        List<InvoiceLineItemResponse> items = invoice.getItems().stream()
                .map(i -> new InvoiceLineItemResponse(
                        i.getId(), i.getLineNumber(), i.getItemCode(), i.getDescription(),
                        i.getQuantity(), i.getUnitOfMeasure(), i.getUnitPrice(),
                        i.getTaxRate(), i.getTaxAmount(), i.getLineSubtotal(), i.getLineTotal()))
                .toList();

        return new InvoiceDetailsResponse(
                invoice.getId(),
                invoice.getInvoiceNumber(),
                invoice.getNormalizedInvoiceNumber(),
                invoice.getExtractedVendorName(),
                invoice.getInvoiceDate(),
                invoice.getDueDate(),
                invoice.getPurchaseOrderReference(),
                invoice.getCurrencyCode(),
                invoice.getSubtotalAmount(),
                invoice.getTaxAmount(),
                invoice.getShippingAmount(),
                invoice.getDiscountAmount(),
                invoice.getTotalAmount(),
                invoice.getProcessingStatus().name(),
                invoice.getDecisionStatus().name(),
                invoice.getSourceFileName(),
                invoice.getFileSizeBytes(),
                invoice.getFileSha256(),
                invoice.getCreatedAt(),
                invoice.getUpdatedAt(),
                items
        );
    }

    @Transactional(readOnly = true)
    public ProcessingRunStatusResponse getProcessingRunStatus(Long invoiceId, Long runId) {
        ProcessingRun run = processingRunRepository.findById(runId)
                .filter(r -> r.getInvoice().getId().equals(invoiceId))
                .orElseThrow(() -> new ApplicationException("PROCESSING_RUN_NOT_FOUND", "Processing run not found", HttpStatus.NOT_FOUND));

        return new ProcessingRunStatusResponse(
                invoiceId,
                run.getId(),
                run.getRunNumber(),
                run.getStatus().name(),
                run.getCurrentStage(),
                run.getProgressPercentage(),
                run.getStartedAt(),
                run.getCompletedAt(),
                run.getErrorCode(),
                run.getErrorMessage()
        );
    }

    @Transactional(readOnly = true)
    public InvoiceExtractionResponse getLatestExtraction(Long invoiceId) {
        if (!invoiceRepository.existsById(invoiceId)) {
            throw new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND);
        }

        InvoiceExtraction extraction = extractionRepository.findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(invoiceId)
                .orElseThrow(() -> new ApplicationException("EXTRACTION_NOT_FOUND", "No extraction result found for invoice " + invoiceId, HttpStatus.NOT_FOUND));

        List<ExtractedFieldDto> fields = extraction.getFields().stream()
                .map(f -> new ExtractedFieldDto(
                        f.getFieldName(), f.getRawValue(), f.getNormalizedValue(),
                        f.getConfidenceScore(), f.getExtractionMethod().name(),
                        f.getSourcePage(), f.getEvidenceQuote(), f.isEvidenceVerified(),
                        f.getFieldStatus().name()))
                .toList();

        List<ExtractedItemDto> items = extraction.getItems().stream()
                .map(i -> new ExtractedItemDto(
                        i.getLineNumber(), i.getDescription(), i.getItemCode(),
                        i.getQuantity(), i.getUnitOfMeasure(), i.getUnitPrice(),
                        i.getTaxRate(), i.getTaxAmount(), i.getLineSubtotal(), i.getLineTotal(),
                        i.getConfidenceScore(), i.getSourcePage(), i.getEvidenceQuote()))
                .toList();

        return new InvoiceExtractionResponse(
                invoiceId,
                extraction.getProcessingRun().getId(),
                extraction.getId(),
                extraction.getExtractionStatus().name(),
                extraction.getAiProvider(),
                extraction.getAiModel(),
                extraction.getExtractorVersion(),
                extraction.getPromptVersion(),
                extraction.getOverallConfidence(),
                extraction.getErrorCode(),
                extraction.getErrorMessage(),
                extraction.getStartedAt(),
                extraction.getCompletedAt(),
                fields,
                items
        );
    }

    @Transactional(readOnly = true)
    public InvoiceDocumentMetadata getDocumentMetadata(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));
        return new InvoiceDocumentMetadata(invoice.getStorageKey(), invoice.getSourceFileName(), invoice.getFileContentType());
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    public record InvoiceDocumentMetadata(String storageKey, String sourceFileName, String contentType) {
    }
}
