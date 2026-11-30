package com.ledgerlens.history;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class HistoryDtos {

    private HistoryDtos() {
    }

    /** One row of the invoice history table. failureCode is the stable error code of the latest failed run, never the raw message. */
    public record InvoiceSummaryResponse(
            Long id,
            String invoiceNumber,
            Long vendorId,
            String vendorName,
            LocalDate invoiceDate,
            String currencyCode,
            BigDecimal totalAmount,
            String processingStatus,
            String decisionStatus,
            String sourceFileName,
            Instant uploadedAt,
            String failureCode
    ) {
    }

    public record ProcessingRunSummaryResponse(
            Long runId,
            Long invoiceId,
            Integer runNumber,
            String sourceFileName,
            String status,
            String currentStage,
            Instant startedAt,
            Instant completedAt,
            Instant createdAt,
            String errorCode
    ) {
    }
}
