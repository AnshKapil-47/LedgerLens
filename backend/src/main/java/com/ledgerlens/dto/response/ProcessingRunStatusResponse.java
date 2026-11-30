package com.ledgerlens.dto.response;

import java.time.Instant;

public record ProcessingRunStatusResponse(
        Long invoiceId,
        Long processingRunId,
        Integer runNumber,
        String status,
        String currentStage,
        Integer progressPercentage,
        Instant startedAt,
        Instant completedAt,
        String errorCode,
        String errorMessage
) {
}
