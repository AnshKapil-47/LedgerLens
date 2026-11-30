package com.ledgerlens.dto.response;

public record UploadInvoiceResponse(
        Long invoiceId,
        Long processingRunId,
        String status,
        String message
) {
}
