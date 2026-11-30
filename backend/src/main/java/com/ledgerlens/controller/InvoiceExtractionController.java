package com.ledgerlens.controller;

import com.ledgerlens.dto.response.InvoiceDetailsResponse;
import com.ledgerlens.dto.response.InvoiceExtractionResponse;
import com.ledgerlens.dto.response.ProcessingRunStatusResponse;
import com.ledgerlens.extraction.InvoiceExtractionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceExtractionController {

    private final InvoiceExtractionService extractionService;

    public InvoiceExtractionController(InvoiceExtractionService extractionService) {
        this.extractionService = extractionService;
    }

    @GetMapping("/{invoiceId}")
    public ResponseEntity<InvoiceDetailsResponse> getInvoiceDetails(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(extractionService.getInvoiceDetails(invoiceId));
    }

    @GetMapping("/{invoiceId}/processing-runs/{runId}")
    public ResponseEntity<ProcessingRunStatusResponse> getProcessingRunStatus(
            @PathVariable Long invoiceId,
            @PathVariable Long runId
    ) {
        return ResponseEntity.ok(extractionService.getProcessingRunStatus(invoiceId, runId));
    }

    @GetMapping("/{invoiceId}/extraction")
    public ResponseEntity<InvoiceExtractionResponse> getExtractionResult(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(extractionService.getLatestExtraction(invoiceId));
    }
}
