package com.ledgerlens.controller;

import com.ledgerlens.document.DocumentStorageService;
import com.ledgerlens.extraction.InvoiceExtractionService;
import com.ledgerlens.extraction.InvoiceExtractionService.InvoiceDocumentMetadata;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves stored PDF documents through a controlled backend endpoint.
 * Filenames in headers are sanitized at upload, and nosniff / no-store headers are set explicitly.
 */
@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceDocumentController {

    private final InvoiceExtractionService extractionService;
    private final DocumentStorageService storageService;

    public InvoiceDocumentController(InvoiceExtractionService extractionService, DocumentStorageService storageService) {
        this.extractionService = extractionService;
        this.storageService = storageService;
    }

    @GetMapping("/{invoiceId}/document")
    public ResponseEntity<Resource> viewOriginalDocument(@PathVariable Long invoiceId) {
        InvoiceDocumentMetadata metadata = extractionService.getDocumentMetadata(invoiceId);
        Resource resource = storageService.loadAsResource(metadata.storageKey());

        ContentDisposition disposition = ContentDisposition.inline()
                .filename(metadata.sourceFileName())
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_PDF)
                .body(resource);
    }
}
