package com.ledgerlens.controller;

import com.ledgerlens.document.DocumentStorageService;
import com.ledgerlens.document.DocumentValidationService;
import com.ledgerlens.document.DocumentValidationService.ValidatedDocument;
import com.ledgerlens.dto.response.UploadInvoiceResponse;
import com.ledgerlens.extraction.InvoiceExtractionOrchestrator;
import com.ledgerlens.extraction.InvoiceExtractionService;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceUploadController {

    private final DocumentValidationService validationService;
    private final DocumentStorageService storageService;
    private final InvoiceExtractionService extractionService;
    private final InvoiceExtractionOrchestrator orchestrator;

    public InvoiceUploadController(
            DocumentValidationService validationService,
            DocumentStorageService storageService,
            InvoiceExtractionService extractionService,
            InvoiceExtractionOrchestrator orchestrator
    ) {
        this.validationService = validationService;
        this.storageService = storageService;
        this.extractionService = extractionService;
        this.orchestrator = orchestrator;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadInvoiceResponse> uploadInvoice(@RequestParam("file") MultipartFile file) {
        ValidatedDocument validated = validationService.validate(file);
        String storageKey = storageService.storePdf(validated.content());
        UploadInvoiceResponse response = extractionService.createQueuedUpload(validated, storageKey);

        try {
            orchestrator.processAsync(response.invoiceId(), response.processingRunId(), storageKey);
        } catch (TaskRejectedException ex) {
            extractionService.persistFailure(
                    response.invoiceId(),
                    response.processingRunId(),
                    "EXECUTOR_QUEUE_FULL",
                    "Extraction task queue is full; please retry later",
                    null,
                    java.time.Instant.now()
            );
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                    new UploadInvoiceResponse(response.invoiceId(), response.processingRunId(), "FAILED",
                            "Processing queue is temporarily full")
            );
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
