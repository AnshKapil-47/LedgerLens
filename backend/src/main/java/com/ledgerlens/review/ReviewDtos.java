package com.ledgerlens.review;

import com.ledgerlens.dto.response.InvoiceDetailsResponse;
import com.ledgerlens.dto.response.InvoiceExtractionResponse;
import com.ledgerlens.dto.response.MatchingResponse;
import com.ledgerlens.dto.response.ValidationResponse;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ReviewDtos {

    private ReviewDtos() {
    }

    // ----- requests (explicit shapes; never bound to entities) -----

    public record CorrectionRequest(
            @NotBlank @Size(max = 64) String fieldName,
            Long invoiceItemId,
            @NotBlank @Size(max = 500) String correctedValue,
            @NotBlank @Size(max = 2000) String reason
    ) {
    }

    public record ApproveRequest(@Size(max = 2000) String comment) {
    }

    public record RejectRequest(@NotBlank @Size(max = 2000) String reason) {
    }

    public record OverrideRequest(
            @NotNull InvoiceDecisionStatus targetDecision,
            @NotBlank @Size(max = 2000) String reason
    ) {
    }

    // ----- responses -----

    public record QueueItem(
            Long invoiceId,
            String invoiceNumber,
            String vendorName,
            BigDecimal totalAmount,
            String currencyCode,
            String processingStatus,
            String decisionStatus,
            Instant uploadedAt
    ) {
    }

    public record QueuePage(
            List<QueueItem> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            long pendingReviewCount
    ) {
    }

    public record VendorInfo(Long id, String vendorCode, String legalName, String displayName, String status) {
    }

    public record CorrectionDto(
            Long id,
            String fieldName,
            Long invoiceItemId,
            String originalValue,
            String correctedValue,
            String reason,
            Long correctedByUserId,
            Instant correctedAt
    ) {
    }

    public record HistoryItem(
            Long id,
            String actionType,
            Long reviewerUserId,
            String reviewerName,
            String reviewerUsername,
            String previousDecision,
            String newDecision,
            String automatedDecision,
            String comment,
            List<CorrectionDto> correctedFields,
            Instant createdAt
    ) {
    }

    public record ReviewDetailResponse(
            InvoiceDetailsResponse invoice,
            VendorInfo vendor,
            InvoiceExtractionResponse originalExtraction,
            String documentUrl,
            MatchingResponse matching,
            ValidationResponse validation,
            String currentDecision,
            String automatedDecision,
            boolean requiresRevalidation,
            List<CorrectionDto> corrections,
            List<HistoryItem> history
    ) {
    }

    public record DecisionResponse(
            Long invoiceId,
            String previousDecision,
            String decisionStatus,
            String actionType,
            Long reviewActionId,
            String performedBy,
            Instant performedAt
    ) {
    }

    public record CorrectionResponse(
            CorrectionDto correction,
            String decisionStatus,
            boolean requiresRevalidation
    ) {
    }
}
