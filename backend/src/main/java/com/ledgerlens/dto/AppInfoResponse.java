package com.ledgerlens.dto;

public record AppInfoResponse(
        String name,
        String version,
        String environment,
        String healthUrl
) {
}
