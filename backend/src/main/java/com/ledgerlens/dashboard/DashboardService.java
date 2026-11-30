package com.ledgerlens.dashboard;

import com.ledgerlens.config.DashboardProperties;
import com.ledgerlens.dashboard.DashboardDtos.DecisionAnalyticsResponse;
import com.ledgerlens.dashboard.DashboardDtos.DecisionBucket;
import com.ledgerlens.dashboard.DashboardDtos.ExceptionsResponse;
import com.ledgerlens.dashboard.DashboardDtos.ProcessingAnalyticsResponse;
import com.ledgerlens.dashboard.DashboardDtos.RecentInvoice;
import com.ledgerlens.dashboard.DashboardDtos.RecentInvoicesResponse;
import com.ledgerlens.dashboard.DashboardDtos.SummaryResponse;
import com.ledgerlens.dashboard.DashboardDtos.TrendPoint;
import com.ledgerlens.dashboard.DashboardDtos.TrendsResponse;
import com.ledgerlens.dashboard.DashboardDtos.VendorOption;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.exception.ApplicationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Validates filters and assembles read-only dashboard figures. It never modifies any data. */
@Service
public class DashboardService {

    private static final int TOP_CODES = 10;
    private static final int RECENT_FAILURES = 10;
    private static final int VENDOR_OPTIONS = 500;

    private final DashboardQueryRepository repository;
    private final DashboardProperties props;
    private final ZoneId zone;

    public DashboardService(DashboardQueryRepository repository, DashboardProperties props) {
        this.repository = repository;
        this.props = props;
        this.zone = props.zone(); // fails fast on an invalid app.dashboard.timezone
    }

    /**
     * Defaults: {@code to} = today and {@code from} = the last {@code defaultRangeDays} days ending at {@code to},
     * both in the configured timezone. Rejects from > to, ranges over {@code maxRangeDays} and bad vendor ids.
     */
    DashboardFilter resolve(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        LocalDate resolvedTo = to != null ? to : LocalDate.now(zone);
        LocalDate resolvedFrom = from != null ? from : resolvedTo.minusDays(props.getDefaultRangeDays() - 1L);
        if (resolvedFrom.isAfter(resolvedTo)) {
            throw bad("INVALID_DATE_RANGE", "The start date must not be after the end date");
        }
        if (ChronoUnit.DAYS.between(resolvedFrom, resolvedTo) + 1 > props.getMaxRangeDays()) {
            throw bad("INVALID_DATE_RANGE", "The date range may not exceed " + props.getMaxRangeDays() + " days");
        }
        if (vendorId != null && vendorId <= 0) {
            throw bad("VALIDATION_ERROR", "vendorId must be a positive number");
        }
        return new DashboardFilter(resolvedFrom, resolvedTo, vendorId, decision, zone);
    }

    @Transactional(readOnly = true)
    public SummaryResponse summary(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        var s = repository.summary(f);
        return new SummaryResponse(f.toApplied(), s.total(), s.approved(), s.pendingReview(), s.rejected(), s.notDecided(),
                s.processingFailures(), s.withoutAmount(), repository.valueByCurrency(f));
    }

    @Transactional(readOnly = true)
    public DecisionAnalyticsResponse decisionAnalytics(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        var s = repository.summary(f);
        // PENDING = uploaded but not evaluated yet. It is part of the total but not of the approval-rate base.
        long decided = s.approved() + s.pendingReview() + s.rejected();
        List<DecisionBucket> buckets = List.of(
                bucket("APPROVED", "Approved", s.approved(), s.total()),
                bucket("PENDING_REVIEW", "Pending review", s.pendingReview(), s.total()),
                bucket("REJECTED", "Rejected", s.rejected(), s.total()),
                bucket("PENDING", "Not yet decided", s.notDecided(), s.total()));
        return new DecisionAnalyticsResponse(f.toApplied(), s.total(), decided, s.approved(), s.pendingReview(),
                s.rejected(), s.notDecided(), percent(s.approved(), decided), buckets,
                "approvalPercentage = approved / (approved + pending review + rejected). Invoices still in the "
                        + "PENDING state (not yet evaluated) are excluded from the base. Null when no invoice has a decision.");
    }

    @Transactional(readOnly = true)
    public TrendsResponse trends(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        List<TrendPoint> points = repository.dailyTrends(f);
        return new TrendsResponse(f.toApplied(), points.stream().mapToLong(TrendPoint::uploaded).sum(), points);
    }

    @Transactional(readOnly = true)
    public ProcessingAnalyticsResponse processing(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        var p = repository.processing(f);
        long finished = p.succeeded() + p.failed();
        return new ProcessingAnalyticsResponse(f.toApplied(), p.invoicesWithRuns(), p.total(), p.succeeded(), p.failed(),
                p.cancelled(), p.queued(), p.running(), p.timed(), p.avgSeconds(),
                percent(p.succeeded(), finished), percent(p.failed(), finished),
                "Rates use finished runs only (succeeded + failed); cancelled, queued and running runs are excluded. "
                        + "Average duration = completed_at - started_at over succeeded/failed runs that have both timestamps "
                        + "and a non-negative duration. Runs belong to invoices uploaded in the selected period.");
    }

    @Transactional(readOnly = true)
    public ExceptionsResponse exceptions(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        var t = repository.exceptionTotals(f);
        return new ExceptionsResponse(f.toApplied(), t.evaluated(), t.affected(), t.failed(), t.warnings(), t.missingData(),
                repository.topExceptionCodes(f, TOP_CODES), repository.recentFailures(f, RECENT_FAILURES),
                "Only the latest validation evaluation of each invoice counts (older evaluations are ignored). "
                        + "Check counts and affected-invoice counts differ: one invoice can have several exceptions. "
                        + "'Missing data' = checks skipped because critical information was unavailable.");
    }

    @Transactional(readOnly = true)
    public RecentInvoicesResponse recent(LocalDate from, LocalDate to, Long vendorId, InvoiceDecisionStatus decision,
                                         String search, String sort, int page, int size) {
        DashboardFilter f = resolve(from, to, vendorId, decision);
        if (page < 0) {
            throw bad("VALIDATION_ERROR", "page must be 0 or greater");
        }
        if (size < 1 || size > props.getMaxPageSize()) {
            throw bad("VALIDATION_ERROR", "size must be between 1 and " + props.getMaxPageSize());
        }
        boolean newestFirst;
        if (sort == null || sort.isBlank() || sort.equalsIgnoreCase("desc")) {
            newestFirst = true;
        } else if (sort.equalsIgnoreCase("asc")) {
            newestFirst = false;
        } else {
            throw bad("VALIDATION_ERROR", "sort must be 'asc' or 'desc'");
        }
        String trimmed = search == null ? "" : search.trim();
        if (trimmed.length() > 100) {
            throw bad("VALIDATION_ERROR", "search must be at most 100 characters");
        }
        String like = trimmed.isEmpty() ? null : DashboardQueryRepository.likePattern(trimmed);

        long total = repository.countRecent(f, like);
        List<RecentInvoice> rows = repository.recent(f, like, newestFirst, size, (long) page * size);
        int totalPages = (int) ((total + size - 1) / size);
        return new RecentInvoicesResponse(f.toApplied(), trimmed.isEmpty() ? null : trimmed, newestFirst ? "desc" : "asc",
                page, size, total, totalPages, rows);
    }

    @Transactional(readOnly = true)
    public List<VendorOption> vendors() {
        return repository.vendorOptions(VENDOR_OPTIONS);
    }

    // ------------------------------------------------------------------ helpers

    private static DecisionBucket bucket(String decision, String label, long count, long total) {
        BigDecimal pct = percent(count, total);
        return new DecisionBucket(decision, label, count, pct == null ? BigDecimal.ZERO.setScale(1) : pct);
    }

    /** Percentage with one decimal; null when the denominator is zero (never divides by zero, never shows a fake 0%). */
    static BigDecimal percent(long numerator, long denominator) {
        if (denominator <= 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP);
    }

    private static ApplicationException bad(String code, String message) {
        return new ApplicationException(code, message, HttpStatus.BAD_REQUEST);
    }
}
