package com.ledgerlens.extraction;

import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.enums.ExtractionMethod;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record ParsedExtractionResult(
        BigDecimal overallConfidence,
        Map<String, Object> structuredJson,
        List<ParsedField> fields,
        List<ParsedLineItem> lineItems
) {
    public record ParsedField(
            String fieldName,
            String rawValue,
            String normalizedValue,
            BigDecimal confidenceScore,
            ExtractionMethod extractionMethod,
            Integer sourcePage,
            String evidenceQuote,
            boolean evidenceVerified,
            ExtractionFieldStatus fieldStatus
    ) {
    }

    public record ParsedLineItem(
            int lineNumber,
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
            String evidenceQuote,
            Map<String, Object> rawData
    ) {
    }
}
