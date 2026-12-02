package com.ledgerlens.config;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final AppProperties appProperties;

    public CorsConfig(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] originPatterns = resolveOriginPatterns(appProperties.getCorsAllowedOrigins());
        registry.addMapping("/**")
                .allowedOriginPatterns(originPatterns)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("Retry-After") // lets the browser read the rate-limit delay
                .allowCredentials(true);
    }

    /**
     * Normalizes configured CORS origin patterns (trim whitespace and trailing slashes)
     * and falls back to {@link AppProperties#DEFAULT_CORS_ALLOWED_ORIGINS} if empty.
     */
    static String[] resolveOriginPatterns(List<String> configuredOrigins) {
        List<String> source = (configuredOrigins == null || configuredOrigins.isEmpty())
                ? AppProperties.DEFAULT_CORS_ALLOWED_ORIGINS
                : configuredOrigins;
        String[] normalized = source.stream()
                .filter(origin -> origin != null)
                .map(CorsConfig::normalizeOriginPattern)
                .filter(origin -> !origin.isEmpty())
                .distinct()
                .toArray(String[]::new);
        if (normalized.length == 0) {
            return AppProperties.DEFAULT_CORS_ALLOWED_ORIGINS.toArray(String[]::new);
        }
        return normalized;
    }

    private static String normalizeOriginPattern(String raw) {
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
