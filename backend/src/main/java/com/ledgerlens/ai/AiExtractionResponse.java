package com.ledgerlens.ai;

public record AiExtractionResponse(
        String provider,
        String model,
        String promptVersion,
        String rawResponseJson
) {
}
