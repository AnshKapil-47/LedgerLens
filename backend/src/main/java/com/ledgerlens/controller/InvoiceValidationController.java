package com.ledgerlens.controller;

import com.ledgerlens.dto.response.ValidationResponse;
import com.ledgerlens.validation.InvoiceValidationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceValidationController {

    private final InvoiceValidationService validationService;

    public InvoiceValidationController(InvoiceValidationService validationService) {
        this.validationService = validationService;
    }

    @PostMapping("/{invoiceId}/validation")
    public ResponseEntity<ValidationResponse> runValidation(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(validationService.executeValidation(invoiceId));
    }

    @GetMapping("/{invoiceId}/validation")
    public ResponseEntity<ValidationResponse> getValidation(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(validationService.getValidation(invoiceId));
    }
}
