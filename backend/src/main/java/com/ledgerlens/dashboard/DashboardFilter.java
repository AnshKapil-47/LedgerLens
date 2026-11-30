package com.ledgerlens.dashboard;

import com.ledgerlens.dashboard.DashboardDtos.AppliedFilters;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Validated, fully resolved dashboard filters. {@code from} and {@code to} are inclusive calendar days in the
 * configured application timezone; invoices are matched on their upload timestamp (invoices.created_at).
 */
record DashboardFilter(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision, ZoneId zone) {

    OffsetDateTime fromInstant() {
        return from.atStartOfDay(zone).toInstant().atOffset(ZoneOffset.UTC);
    }

    /** Exclusive upper bound: start of the day after {@code to}. */
    OffsetDateTime toExclusiveInstant() {
        return to.plusDays(1).atStartOfDay(zone).toInstant().atOffset(ZoneOffset.UTC);
    }

    AppliedFilters toApplied() {
        return new AppliedFilters(from, to, vendorId, decision == null ? null : decision.name(), zone.getId());
    }
}
