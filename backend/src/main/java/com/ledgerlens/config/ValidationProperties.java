package com.ledgerlens.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Business thresholds for Phase 5 validation. All values are absolute monetary amounts
 * in the invoice currency; none of them are hardcoded in validator logic.
 */
@ConfigurationProperties(prefix = "app.validation")
public class ValidationProperties {

    /** Max |expected - actual| for invoice total, line subtotals/totals and quantity x price checks. */
    private BigDecimal amountTolerance = new BigDecimal("0.01");

    /** Slack allowed when comparing an invoice allocation against the remaining purchase order amount. */
    private BigDecimal poAmountTolerance = new BigDecimal("0.01");

    /** Max |expected - actual| for invoice tax vs line tax and line rate x subtotal checks. */
    private BigDecimal taxTolerance = new BigDecimal("0.02");

    /** Decimal places used (HALF_UP) when computing expected monetary values. */
    private int monetaryScale = 2;

    public BigDecimal getAmountTolerance() {
        return amountTolerance;
    }

    public void setAmountTolerance(BigDecimal amountTolerance) {
        this.amountTolerance = amountTolerance;
    }

    public BigDecimal getPoAmountTolerance() {
        return poAmountTolerance;
    }

    public void setPoAmountTolerance(BigDecimal poAmountTolerance) {
        this.poAmountTolerance = poAmountTolerance;
    }

    public BigDecimal getTaxTolerance() {
        return taxTolerance;
    }

    public void setTaxTolerance(BigDecimal taxTolerance) {
        this.taxTolerance = taxTolerance;
    }

    public int getMonetaryScale() {
        return monetaryScale;
    }

    public void setMonetaryScale(int monetaryScale) {
        this.monetaryScale = monetaryScale;
    }
}
