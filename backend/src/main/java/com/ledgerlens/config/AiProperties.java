package com.ledgerlens.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Invoice-extraction settings that complement Spring AI's native {@code spring.ai.google.genai.*} properties.
 */
@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {

    /** Maximum characters of document text sent to the model. */
    private int maxInputLength = 40_000;

    /** Ask Gemini for native JSON output (responseMimeType=application/json). */
    private boolean jsonMode = true;

    /** Request timeout applied to the Google GenAI HTTP client. */
    private Duration timeout = Duration.ofSeconds(45);

    /** Total HTTP attempts per extraction request (1 initial + bounded retries, max 3). */
    private int maxAttempts = 2;

    /** Internal/test-only base URL override (never used for OpenAI/OpenRouter; defaults to Gemini API). */
    private String baseUrlOverride;

    /** Development only: log a sanitised diagnostic (stage, cause chain, throw site) for unclassified AI failures. */
    private boolean diagnostics = false;

    private final Vision vision = new Vision();

    public int getMaxInputLength() {
        return maxInputLength;
    }

    public void setMaxInputLength(int maxInputLength) {
        this.maxInputLength = maxInputLength;
    }

    public boolean isJsonMode() {
        return jsonMode;
    }

    public void setJsonMode(boolean jsonMode) {
        this.jsonMode = jsonMode;
    }

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        if (timeout != null && !timeout.isNegative() && !timeout.isZero()) {
            this.timeout = timeout;
        }
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public String getBaseUrlOverride() {
        return baseUrlOverride;
    }

    public void setBaseUrlOverride(String baseUrlOverride) {
        this.baseUrlOverride = baseUrlOverride;
    }

    public boolean isDiagnostics() {
        return diagnostics;
    }

    public void setDiagnostics(boolean diagnostics) {
        this.diagnostics = diagnostics;
    }

    public Vision getVision() {
        return vision;
    }

    /** Scanned / image-only pages are rendered and sent to a vision-capable model. */
    public static class Vision {
        private boolean enabled = true;
        private int renderDpi = 150;
        /** png or jpeg. */
        private String imageFormat = "png";
        /** Reject a page whose rendered bitmap would exceed this many pixels (memory guard, checked BEFORE rendering). */
        private long maxPixelsPerPage = 20_000_000L;
        private long maxBytesPerImage = 4L * 1024 * 1024;
        private long maxTotalBytes = 12L * 1024 * 1024;
        /** Maximum number of page images in one request. */
        private int maxPages = 10;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getRenderDpi() {
            return renderDpi;
        }

        public void setRenderDpi(int renderDpi) {
            this.renderDpi = renderDpi;
        }

        public String getImageFormat() {
            return imageFormat;
        }

        public void setImageFormat(String imageFormat) {
            this.imageFormat = imageFormat;
        }

        public long getMaxPixelsPerPage() {
            return maxPixelsPerPage;
        }

        public void setMaxPixelsPerPage(long maxPixelsPerPage) {
            this.maxPixelsPerPage = maxPixelsPerPage;
        }

        public long getMaxBytesPerImage() {
            return maxBytesPerImage;
        }

        public void setMaxBytesPerImage(long maxBytesPerImage) {
            this.maxBytesPerImage = maxBytesPerImage;
        }

        public long getMaxTotalBytes() {
            return maxTotalBytes;
        }

        public void setMaxTotalBytes(long maxTotalBytes) {
            this.maxTotalBytes = maxTotalBytes;
        }

        public int getMaxPages() {
            return maxPages;
        }

        public void setMaxPages(int maxPages) {
            this.maxPages = maxPages;
        }
    }
}
