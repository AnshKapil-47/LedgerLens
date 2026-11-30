package com.ledgerlens.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.template.NoOpTemplateRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * Configures the native Google GenAI (Gemini Developer API) SDK client and the
 * single internal {@link ChatClient}
 * used by invoice extraction and diagnostics. Nothing is called over the
 * network at startup.
 */
@Configuration(proxyBeanMethods = false)
public class InvoiceExtractionChatClientConfig {

    private static final String UNCONFIGURED_KEY_PLACEHOLDER = "missing-gemini-api-key";

    /**
     * Builds the Gemini Developer API client using properties from
     * {@link Environment} (safe even if Spring AI's
     * auto-configuration conditions inspect {@code GoogleGenAiChatModel} before
     * configuration-property post-processing).
     */
    @Bean
    @ConditionalOnMissingBean(Client.class)
    public static Client googleGenAiClient(Environment environment) {
        String configuredKey = environment.getProperty("spring.ai.google.genai.api-key", "");
        String apiKey = StringUtils.hasText(configuredKey) ? configuredKey.trim() : UNCONFIGURED_KEY_PLACEHOLDER;

        String rawTimeout = environment.getProperty("app.ai.timeout", "45s");
        Duration timeout = StringUtils.hasText(rawTimeout)
                ? DurationStyle.detectAndParse(rawTimeout.trim())
                : Duration.ofSeconds(45);
        if (timeout.isNegative() || timeout.isZero()) {
            timeout = Duration.ofSeconds(45);
        }
        int configuredAttempts = environment.getProperty("app.ai.max-attempts", Integer.class, 2);
        int boundedAttempts = Math.min(3, Math.max(1, configuredAttempts));

        HttpOptions.Builder httpOptions = HttpOptions.builder()
                .timeout((int) Math.min(Integer.MAX_VALUE, timeout.toMillis()))
                .retryOptions(HttpRetryOptions.builder().attempts(boundedAttempts).build());

        String baseUrlOverride = environment.getProperty("app.ai.base-url-override", "");
        if (StringUtils.hasText(baseUrlOverride)) {
            httpOptions.baseUrl(baseUrlOverride.trim());
        }

        return Client.builder()
                .apiKey(apiKey)
                .httpOptions(httpOptions.build())
                .build();
    }

    @Bean
    public ChatClient invoiceExtractionChatClient(
            ChatClient.Builder builder,
            AiProperties aiProperties,
            @Value("${spring.ai.google.genai.chat.model:}") String model) {
        GoogleGenAiChatOptions.Builder options = GoogleGenAiChatOptions.builder().temperature(0.0);
        if (StringUtils.hasText(model)) {
            options.model(model.trim());
        }
        if (aiProperties.isJsonMode()) {
            options.responseMimeType("application/json");
        }
        return builder
                // Prompts contain literal JSON braces and untrusted document text: never treat
                // them as {placeholders}.
                .defaultTemplateRenderer(new NoOpTemplateRenderer())
                .defaultOptions(options)
                .build();
    }
}
