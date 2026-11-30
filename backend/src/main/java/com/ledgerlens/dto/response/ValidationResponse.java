package com.ledgerlens.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ValidationResponse(
        Long invoiceId,
        Long processingRunId,
        String decisionStatus,
        List<String> decisionReasons,
        Instant evaluatedAt,
        Summary summary,
        List<CheckDto> passedChecks,
        List<CheckDto> failedChecks,
        List<CheckDto> warningChecks,
        List<CheckDto> skippedChecks
) {
    public record Summary(int passed, int failed, int warnings, int skipped) {
    }

    public record CheckDto(
            String checkCode,
            String checkName,
            String result,
            String severity,
            String expectedValue,
            String actualValue,
            String message,
            Map<String, Object> evidence
    ) {
    }
}
