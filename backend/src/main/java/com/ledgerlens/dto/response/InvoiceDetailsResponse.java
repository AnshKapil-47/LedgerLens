package com.ledgerlens.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record InvoiceDetailsResponse(
        Long id,
        String invoiceNumber,
        String normalizedInvoiceNumber,
        String extractedVendorName,
        LocalDate invoiceDate,
        LocalDate dueDate,
        String purchaseOrderReference,
        String currencyCode,
        BigDecimal subtotalAmount,
        BigDecimal taxAmount,
        BigDecimal shippingAmount,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        String processingStatus,
        String decisionStatus,
        String sourceFileName,
        Long fileSizeBytes,
        String fileSha256,
        Instant createdAt,
        Instant updatedAt,
        List<InvoiceLineItemResponse> items
) {
    public record InvoiceLineItemResponse(
            Long id,
            Integer lineNumber,
            String itemCode,
            String description,
            BigDecimal quantity,
            String unitOfMeasure,
            BigDecimal unitPrice,
            BigDecimal taxRate,
            BigDecimal taxAmount,
            BigDecimal lineSubtotal,
            BigDecimal lineTotal
    ) {
    }
}
