package com.ledgerlens.config;

import java.time.DateTimeException;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dashboard settings. The timezone defines what "a day" means for filters and daily trends. */
@ConfigurationProperties(prefix = "app.dashboard")
public class DashboardProperties {

    /** IANA zone id, e.g. UTC or Asia/Kolkata. Validated at startup. */
    private String timezone = "UTC";
    private int defaultRangeDays = 30;
    private int maxRangeDays = 366;
    private int maxPageSize = 100;

    public ZoneId zone() {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException ex) {
            throw new IllegalStateException("app.dashboard.timezone is not a valid zone id: " + timezone, ex);
        }
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public int getDefaultRangeDays() {
        return defaultRangeDays;
    }

    public void setDefaultRangeDays(int defaultRangeDays) {
        this.defaultRangeDays = defaultRangeDays;
    }

    public int getMaxRangeDays() {
        return maxRangeDays;
    }

    public void setMaxRangeDays(int maxRangeDays) {
        this.maxRangeDays = maxRangeDays;
    }

    public int getMaxPageSize() {
        return maxPageSize;
    }

    public void setMaxPageSize(int maxPageSize) {
        this.maxPageSize = maxPageSize;
    }
}
