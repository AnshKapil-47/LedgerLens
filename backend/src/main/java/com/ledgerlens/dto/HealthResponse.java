package com.ledgerlens.dto;

public record HealthResponse(
        String status,
        String service,
        String version,
        String environment
) {
}
