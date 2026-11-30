package com.ledgerlens.dto;

public record ReadinessResponse(
        String status,
        String database,
        String service,
        String version
) {
}
