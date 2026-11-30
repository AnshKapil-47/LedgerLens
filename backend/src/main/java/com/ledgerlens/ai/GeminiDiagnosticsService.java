package com.ledgerlens.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * On-demand diagnostic check to verify native Gemini connectivity and model availability without touching invoice
 * records or running automatically on startup. Never exposes credentials.
 */
@Service
public class GeminiDiagnosticsService {

    private static final Logger log = LoggerFactory.getLogger(GeminiDiagnosticsService.class);

    private final ChatClient.Builder chatClientBuilder;
    private final String apiKey;
    private final String model;

    public GeminiDiagnosticsService(
            ChatClient.Builder chatClientBuilder,
            @Value("${spring.ai.google.genai.api-key:}") String apiKey,
            @Value("${spring.ai.google.genai.chat.model:}") String model
    ) {
        this.chatClientBuilder = chatClientBuilder;
        this.apiKey = apiKey;
        this.model = model;
    }

    public DiagnosticResult checkAvailability() {
        long startNanos = System.nanoTime();
        if (apiKey == null || apiKey.isBlank()) {
            return new DiagnosticResult(SpringAiInvoiceExtractionClient.PROVIDER, model,
                    "UNCONFIGURED", 0L, null, "AI_CREDENTIALS_MISSING", "GEMINI_API_KEY is not configured");
        }
        if (model == null || model.isBlank()) {
            return new DiagnosticResult(SpringAiInvoiceExtractionClient.PROVIDER, model,
                    "UNCONFIGURED", 0L, null, "AI_MODEL_MISSING", "GEMINI_MODEL is not configured");
        }

        try {
            String response = chatClientBuilder.clone()
                    .build()
                    .prompt()
                    .options(GoogleGenAiChatOptions.builder()
                            .model(model)
                            .temperature(0.0)
                            .maxOutputTokens(16)
                            .responseMimeType("text/plain"))
                    .user("Reply with the single word: OK")
                    .call()
                    .content();
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (response == null || response.isBlank()) {
                return new DiagnosticResult(SpringAiInvoiceExtractionClient.PROVIDER, model,
                        "DOWN", elapsedMs, null, "AI_INVALID_RESPONSE", "Gemini returned an empty response");
            }
            String preview = response.trim();
            if (preview.length() > 64) {
                preview = preview.substring(0, 64);
            }
            log.info("Gemini diagnostic check succeeded provider={} model={} latencyMs={}",
                    SpringAiInvoiceExtractionClient.PROVIDER, model, elapsedMs);
            return new DiagnosticResult(SpringAiInvoiceExtractionClient.PROVIDER, model,
                    "UP", elapsedMs, preview, null, null);
        } catch (RuntimeException ex) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            AiClientException mapped = SpringAiInvoiceExtractionClient.mapException(ex, false);
            log.warn("Gemini diagnostic check failed provider={} model={} code={}",
                    SpringAiInvoiceExtractionClient.PROVIDER, model, mapped.getErrorCode());
            return new DiagnosticResult(SpringAiInvoiceExtractionClient.PROVIDER, model,
                    "DOWN", elapsedMs, null, mapped.getErrorCode(), mapped.getMessage());
        }
    }

    public record DiagnosticResult(
            String provider,
            String model,
            String status,
            long latencyMs,
            String responsePreview,
            String errorCode,
            String errorMessage
    ) {
    }
}
