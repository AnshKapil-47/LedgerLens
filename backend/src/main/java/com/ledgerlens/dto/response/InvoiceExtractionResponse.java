package com.ledgerlens.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record InvoiceExtractionResponse(
        Long invoiceId,
        Long processingRunId,
        Long extractionId,
        String extractionStatus,
        String aiProvider,
        String aiModel,
        String extractorVersion,
        String promptVersion,
        BigDecimal overallConfidence,
        String errorCode,
        String errorMessage,
        Instant startedAt,
        Instant completedAt,
        List<ExtractedFieldDto> fields,
        List<ExtractedItemDto> items
) {
    public record ExtractedFieldDto(
            String fieldName,
            String rawValue,
            String normalizedValue,
            BigDecimal confidenceScore,
            String extractionMethod,
            Integer sourcePage,
            String evidenceQuote,
            boolean evidenceVerified,
            String fieldStatus
    ) {
    }

    public record ExtractedItemDto(
            Integer lineNumber,
            String description,
            String itemCode,
            BigDecimal quantity,
            String unitOfMeasure,
            BigDecimal unitPrice,
            BigDecimal taxRate,
            BigDecimal taxAmount,
            BigDecimal lineSubtotal,
            BigDecimal lineTotal,
            BigDecimal confidenceScore,
            Integer sourcePage,
            String evidenceQuote
    ) {
    }
}
