package com.ledgerlens.dto;

import java.util.Map;

public record ErrorResponse(ErrorDetail error) {

    public record ErrorDetail(
            String code,
            String message,
            Map<String, String> details
    ) {
    }
}
