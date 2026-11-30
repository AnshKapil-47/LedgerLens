package com.ledgerlens.controller;

import com.ledgerlens.dto.response.MatchingResponse;
import com.ledgerlens.matching.PurchaseOrderMatchingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceMatchingController {

    private final PurchaseOrderMatchingService matchingService;

    public InvoiceMatchingController(PurchaseOrderMatchingService matchingService) {
        this.matchingService = matchingService;
    }

    @PostMapping("/{invoiceId}/matching")
    public ResponseEntity<MatchingResponse> runMatching(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(matchingService.executeMatching(invoiceId));
    }

    @GetMapping("/{invoiceId}/matches")
    public ResponseEntity<MatchingResponse> getMatches(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(matchingService.getMatches(invoiceId));
    }
}
