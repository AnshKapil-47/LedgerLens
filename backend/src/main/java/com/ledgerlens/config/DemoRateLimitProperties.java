package com.ledgerlens.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rate-limit")
public class DemoRateLimitProperties {

    private boolean enabled = true;
    private int maxUploadsPerHour = 15;
    private int maxExpensiveOpsPerHour = 60;
    private long windowSeconds = 3600;
    private int maxTrackedIps = 10_000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxUploadsPerHour() {
        return maxUploadsPerHour;
    }

    public void setMaxUploadsPerHour(int maxUploadsPerHour) {
        this.maxUploadsPerHour = maxUploadsPerHour;
    }

    public int getMaxExpensiveOpsPerHour() {
        return maxExpensiveOpsPerHour;
    }

    public void setMaxExpensiveOpsPerHour(int maxExpensiveOpsPerHour) {
        this.maxExpensiveOpsPerHour = maxExpensiveOpsPerHour;
    }

    public long getWindowSeconds() {
        return windowSeconds;
    }

    public void setWindowSeconds(long windowSeconds) {
        this.windowSeconds = windowSeconds;
    }

    public int getMaxTrackedIps() {
        return maxTrackedIps;
    }

    public void setMaxTrackedIps(int maxTrackedIps) {
        this.maxTrackedIps = maxTrackedIps;
    }
}
