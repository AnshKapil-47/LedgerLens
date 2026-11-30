package com.ledgerlens.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Response shapes for the dashboard APIs. Aggregates only; no entities, no raw audit payloads. */
public final class DashboardDtos {

    private DashboardDtos() {
    }

    /** The filters actually applied (defaults resolved), so the client can show and reset them. */
    public record AppliedFilters(LocalDate from, LocalDate to, Long vendorId, String decisionStatus, String timezone) {
    }

    public record CurrencyTotal(String currency, long invoiceCount, BigDecimal totalAmount, BigDecimal approvedAmount) {
    }

    public record SummaryResponse(
            AppliedFilters filters,
            long totalInvoices,
            long approved,
            long pendingReview,
            long rejected,
            long notYetDecided,
            long processingFailures,
            long invoicesWithoutAmount,
            List<CurrencyTotal> valueByCurrency
    ) {
    }

    public record DecisionBucket(String decision, String label, long count, BigDecimal percentOfTotal) {
    }

    public record DecisionAnalyticsResponse(
            AppliedFilters filters,
            long totalInvoices,
            long decidedInvoices,
            long approved,
            long pendingReview,
            long rejected,
            long notYetDecided,
            BigDecimal approvalPercentage,
            List<DecisionBucket> distribution,
            String approvalDefinition
    ) {
    }

    public record TrendPoint(LocalDate date, long uploaded, long approved, long rejected, long pendingReview) {
    }

    public record TrendsResponse(AppliedFilters filters, long totalUploaded, List<TrendPoint> points) {
    }

    public record ProcessingAnalyticsResponse(
            AppliedFilters filters,
            long invoicesWithRuns,
            long totalRuns,
            long succeeded,
            long failed,
            long cancelled,
            long queued,
            long running,
            long runsWithDuration,
            Double averageDurationSeconds,
            BigDecimal successRatePercent,
            BigDecimal failureRatePercent,
            String definition
    ) {
    }

    public record ExceptionCode(String code, String explanation, long failed, long warnings, long missingData, long invoicesAffected) {
    }

    public record ProcessingFailure(
            long runId,
            long invoiceId,
            String invoiceNumber,
            String sourceFileName,
            int runNumber,
            String errorCode,
            String explanation,
            Instant occurredAt
    ) {
    }

    public record ExceptionsResponse(
            AppliedFilters filters,
            long evaluatedInvoices,
            long affectedInvoices,
            long failedChecks,
            long warningChecks,
            long missingDataChecks,
            List<ExceptionCode> topCodes,
            List<ProcessingFailure> recentFailures,
            String definition
    ) {
    }

    public record RecentInvoice(
            long invoiceId,
            String invoiceNumber,
            String vendorName,
            BigDecimal totalAmount,
            String currencyCode,
            String processingStatus,
            String decisionStatus,
            Instant uploadedAt
    ) {
    }

    public record RecentInvoicesResponse(
            AppliedFilters filters,
            String search,
            String sort,
            int page,
            int size,
            long totalElements,
            int totalPages,
            List<RecentInvoice> content
    ) {
    }

    public record VendorOption(long id, String name) {
    }
}
