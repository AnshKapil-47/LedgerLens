package com.ledgerlens.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record MatchingResponse(
        Long invoiceId,
        String vendorIdentificationStatus,
        MatchedVendorDto matchedVendor,
        String referencedPoNumber,
        String headerMatchingStatus,
        String headerExplanation,
        List<HeaderMatchDto> purchaseOrderMatches,
        List<LineItemMatchDto> lineItemMatches,
        List<UnmatchedLineItemDto> unmatchedItems
) {
    public record MatchedVendorDto(
            Long id,
            String vendorCode,
            String legalName,
            String displayName
    ) {
    }

    public record HeaderMatchDto(
            Long matchId,
            Long purchaseOrderId,
            String poNumber,
            String matchStatus,
            String matchingMethod,
            BigDecimal matchScore,
            BigDecimal matchedAmount,
            String explanation
    ) {
    }

    public record LineItemMatchDto(
            Long matchId,
            Long invoiceItemId,
            Integer invoiceLineNumber,
            Long purchaseOrderItemId,
            Integer poLineNumber,
            String poNumber,
            String matchStatus,
            String matchingMethod,
            BigDecimal matchScore,
            BigDecimal matchedQuantity,
            BigDecimal matchedAmount,
            String explanation
    ) {
    }

    public record UnmatchedLineItemDto(
            Long invoiceItemId,
            Integer lineNumber,
            String itemCode,
            String description,
            String reason
    ) {
    }
}
