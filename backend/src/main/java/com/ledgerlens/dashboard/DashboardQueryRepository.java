package com.ledgerlens.dashboard;

import com.ledgerlens.dashboard.DashboardDtos.CurrencyTotal;
import com.ledgerlens.dashboard.DashboardDtos.ExceptionCode;
import com.ledgerlens.dashboard.DashboardDtos.ProcessingFailure;
import com.ledgerlens.dashboard.DashboardDtos.RecentInvoice;
import com.ledgerlens.dashboard.DashboardDtos.TrendPoint;
import com.ledgerlens.dashboard.DashboardDtos.VendorOption;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only aggregate queries for the dashboard. PostgreSQL-specific SQL (FILTER, DISTINCT ON, generate_series,
 * AT TIME ZONE, ILIKE) is used on purpose so that every figure is computed by the database in one pass; nothing
 * is aggregated in Java and there is no per-invoice query. Every value is a bound parameter. The only text
 * spliced into SQL is fixed fragments chosen by this class (filter clauses, ASC/DESC from a whitelist).
 *
 * <p>All figures are computed over the same "filtered invoice set": invoices whose upload time falls in the
 * selected days, optionally restricted to one vendor and one decision status. Processing runs and validation
 * checks are reached through that set, so invoice counts and run counts stay separate by construction.
 */
@Repository
class DashboardQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    DashboardQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ filter building

    private static String where(DashboardFilter f) {
        StringBuilder sb = new StringBuilder("i.created_at >= :fromTs AND i.created_at < :toTs");
        if (f.vendorId() != null) {
            sb.append(" AND i.vendor_id = :vendorId");
        }
        if (f.decision() != null) {
            sb.append(" AND i.decision_status = :decision");
        }
        return sb.toString();
    }

    private static MapSqlParameterSource params(DashboardFilter f) {
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("fromTs", f.fromInstant())
                .addValue("toTs", f.toExclusiveInstant());
        if (f.vendorId() != null) {
            p.addValue("vendorId", f.vendorId());
        }
        if (f.decision() != null) {
            p.addValue("decision", f.decision().name());
        }
        return p;
    }

    // ------------------------------------------------------------------ summary and decisions

    record SummaryRow(long total, long approved, long pendingReview, long rejected, long notDecided,
                      long processingFailures, long withoutAmount) {
    }

    /** One pass over the invoice set; counts distinct invoices (one row per invoice). */
    SummaryRow summary(DashboardFilter f) {
        String sql = "SELECT count(*) AS total, "
                + "count(*) FILTER (WHERE i.decision_status = 'APPROVED') AS approved, "
                + "count(*) FILTER (WHERE i.decision_status = 'PENDING_REVIEW') AS pending_review, "
                + "count(*) FILTER (WHERE i.decision_status = 'REJECTED') AS rejected, "
                + "count(*) FILTER (WHERE i.decision_status = 'PENDING') AS not_decided, "
                + "count(*) FILTER (WHERE i.processing_status = 'FAILED') AS processing_failures, "
                + "count(*) FILTER (WHERE i.total_amount IS NULL) AS without_amount "
                + "FROM invoices i WHERE " + where(f);
        return jdbc.queryForObject(sql, params(f), (rs, n) -> new SummaryRow(rs.getLong("total"), rs.getLong("approved"),
                rs.getLong("pending_review"), rs.getLong("rejected"), rs.getLong("not_decided"),
                rs.getLong("processing_failures"), rs.getLong("without_amount")));
    }

    /** Totals grouped by currency; amounts in different currencies are never added together. */
    List<CurrencyTotal> valueByCurrency(DashboardFilter f) {
        String sql = "SELECT COALESCE(NULLIF(upper(btrim(i.currency_code)), ''), 'UNKNOWN') AS currency, "
                + "count(*) AS invoices, sum(i.total_amount) AS total, "
                + "sum(i.total_amount) FILTER (WHERE i.decision_status = 'APPROVED') AS approved "
                + "FROM invoices i WHERE " + where(f) + " AND i.total_amount IS NOT NULL "
                + "GROUP BY 1 ORDER BY 1";
        return jdbc.query(sql, params(f), (rs, n) -> new CurrencyTotal(rs.getString("currency"), rs.getLong("invoices"),
                rs.getBigDecimal("total"), orZero(rs.getBigDecimal("approved"))));
    }

    // ------------------------------------------------------------------ daily trends

    /**
     * One row per calendar day in the range (days without invoices are returned as zeros), counting invoices by
     * their upload day in the application timezone and by their CURRENT decision. Runs are never joined.
     */
    List<TrendPoint> dailyTrends(DashboardFilter f) {
        String sql = "WITH days AS (SELECT CAST(d AS date) AS day FROM generate_series("
                + "CAST(:fromDate AS date), CAST(:toDate AS date), INTERVAL '1 day') AS d), "
                + "inv AS (SELECT CAST((i.created_at AT TIME ZONE :zone) AS date) AS day, i.decision_status "
                + "FROM invoices i WHERE " + where(f) + ") "
                + "SELECT days.day AS day, count(inv.day) AS uploaded, "
                + "count(*) FILTER (WHERE inv.decision_status = 'APPROVED') AS approved, "
                + "count(*) FILTER (WHERE inv.decision_status = 'REJECTED') AS rejected, "
                + "count(*) FILTER (WHERE inv.decision_status = 'PENDING_REVIEW') AS pending_review "
                + "FROM days LEFT JOIN inv ON inv.day = days.day GROUP BY days.day ORDER BY days.day";
        MapSqlParameterSource p = params(f).addValue("fromDate", f.from()).addValue("toDate", f.to())
                .addValue("zone", f.zone().getId());
        return jdbc.query(sql, p, (rs, n) -> new TrendPoint(rs.getObject("day", LocalDate.class), rs.getLong("uploaded"),
                rs.getLong("approved"), rs.getLong("rejected"), rs.getLong("pending_review")));
    }

    // ------------------------------------------------------------------ processing runs

    record ProcessingRow(long invoicesWithRuns, long total, long succeeded, long failed, long cancelled, long queued,
                         long running, long timed, Double avgSeconds) {
    }

    /**
     * Run counts and the average duration. A duration only counts for finished (SUCCEEDED/FAILED) runs that have
     * both timestamps and completed_at >= started_at; queued/running runs, null timestamps and negative
     * durations are excluded from the average.
     */
    ProcessingRow processing(DashboardFilter f) {
        String valid = "pr.status IN ('SUCCEEDED', 'FAILED') AND pr.started_at IS NOT NULL "
                + "AND pr.completed_at IS NOT NULL AND pr.completed_at >= pr.started_at";
        String sql = "SELECT count(DISTINCT pr.invoice_id) AS invoices_with_runs, count(pr.id) AS total, "
                + "count(*) FILTER (WHERE pr.status = 'SUCCEEDED') AS succeeded, "
                + "count(*) FILTER (WHERE pr.status = 'FAILED') AS failed, "
                + "count(*) FILTER (WHERE pr.status = 'CANCELLED') AS cancelled, "
                + "count(*) FILTER (WHERE pr.status = 'QUEUED') AS queued, "
                + "count(*) FILTER (WHERE pr.status = 'RUNNING') AS running, "
                + "count(*) FILTER (WHERE " + valid + ") AS timed, "
                + "avg(EXTRACT(EPOCH FROM (pr.completed_at - pr.started_at))) FILTER (WHERE " + valid + ") AS avg_seconds "
                + "FROM processing_runs pr JOIN invoices i ON i.id = pr.invoice_id WHERE " + where(f);
        return jdbc.queryForObject(sql, params(f), (rs, n) -> {
            BigDecimal avg = rs.getBigDecimal("avg_seconds");
            return new ProcessingRow(rs.getLong("invoices_with_runs"), rs.getLong("total"), rs.getLong("succeeded"),
                    rs.getLong("failed"), rs.getLong("cancelled"), rs.getLong("queued"), rs.getLong("running"),
                    rs.getLong("timed"), avg == null ? null : avg.doubleValue());
        });
    }

    // ------------------------------------------------------------------ exceptions

    /**
     * Latest applicable validation evaluation per invoice = the checks stored on the invoice's most recent
     * processing run that has any validation checks (Phase 5 updates checks in place per run, so older runs
     * hold superseded evaluations and are ignored). DISTINCT ON picks one run per invoice.
     */
    private static String latestEvaluationCte(DashboardFilter f) {
        return "WITH latest AS (SELECT DISTINCT ON (pr.invoice_id) pr.invoice_id, pr.id AS run_id "
                + "FROM processing_runs pr WHERE EXISTS (SELECT 1 FROM validation_checks vc WHERE vc.processing_run_id = pr.id) "
                + "AND pr.invoice_id IN (SELECT i.id FROM invoices i WHERE " + where(f) + ") "
                + "ORDER BY pr.invoice_id, pr.run_number DESC) ";
    }

    /** FAILED, WARNING, and SKIPPED checks of ERROR/CRITICAL severity (critical data missing) are exceptions. */
    private static final String EXCEPTION_PREDICATE = "(vc.result IN ('FAILED', 'WARNING') "
            + "OR (vc.result = 'SKIPPED' AND vc.severity IN ('ERROR', 'CRITICAL')))";

    record ExceptionTotals(long evaluated, long affected, long failed, long warnings, long missingData) {
    }

    ExceptionTotals exceptionTotals(DashboardFilter f) {
        String sql = latestEvaluationCte(f)
                + ", exc AS (SELECT latest.invoice_id, vc.result FROM latest JOIN validation_checks vc "
                + "ON vc.processing_run_id = latest.run_id WHERE " + EXCEPTION_PREDICATE + ") "
                + "SELECT (SELECT count(*) FROM latest) AS evaluated, "
                + "count(DISTINCT exc.invoice_id) AS affected, "
                + "count(*) FILTER (WHERE exc.result = 'FAILED') AS failed, "
                + "count(*) FILTER (WHERE exc.result = 'WARNING') AS warnings, "
                + "count(*) FILTER (WHERE exc.result = 'SKIPPED') AS missing FROM exc";
        return jdbc.queryForObject(sql, params(f), (rs, n) -> new ExceptionTotals(rs.getLong("evaluated"),
                rs.getLong("affected"), rs.getLong("failed"), rs.getLong("warnings"), rs.getLong("missing")));
    }

    List<ExceptionCode> topExceptionCodes(DashboardFilter f, int limit) {
        String sql = latestEvaluationCte(f)
                + "SELECT vc.check_code AS code, "
                + "count(*) FILTER (WHERE vc.result = 'FAILED') AS failed, "
                + "count(*) FILTER (WHERE vc.result = 'WARNING') AS warnings, "
                + "count(*) FILTER (WHERE vc.result = 'SKIPPED') AS missing, "
                + "count(DISTINCT latest.invoice_id) AS invoices "
                + "FROM latest JOIN validation_checks vc ON vc.processing_run_id = latest.run_id "
                + "WHERE " + EXCEPTION_PREDICATE + " GROUP BY vc.check_code "
                + "ORDER BY count(*) DESC, vc.check_code ASC LIMIT :limit";
        return jdbc.query(sql, params(f).addValue("limit", limit), (rs, n) -> new ExceptionCode(rs.getString("code"),
                ExceptionCatalog.checkExplanation(rs.getString("code")), rs.getLong("failed"), rs.getLong("warnings"),
                rs.getLong("missing"), rs.getLong("invoices")));
    }

    /** Raw error_message is deliberately not selected: it can contain server paths or provider details. */
    List<ProcessingFailure> recentFailures(DashboardFilter f, int limit) {
        String sql = "SELECT pr.id AS run_id, pr.invoice_id, i.invoice_number, i.source_file_name, pr.run_number, "
                + "pr.error_code, COALESCE(pr.completed_at, pr.created_at) AS occurred_at "
                + "FROM processing_runs pr JOIN invoices i ON i.id = pr.invoice_id "
                + "WHERE pr.status = 'FAILED' AND " + where(f)
                + " ORDER BY COALESCE(pr.completed_at, pr.created_at) DESC, pr.id DESC LIMIT :limit";
        return jdbc.query(sql, params(f).addValue("limit", limit), (rs, n) -> new ProcessingFailure(rs.getLong("run_id"),
                rs.getLong("invoice_id"), rs.getString("invoice_number"), rs.getString("source_file_name"),
                rs.getInt("run_number"), rs.getString("error_code"),
                ExceptionCatalog.processingExplanation(rs.getString("error_code")), instant(rs, "occurred_at")));
    }

    // ------------------------------------------------------------------ recent invoices

    private static String searchClause() {
        return " AND (i.invoice_number ILIKE :search ESCAPE '\\' OR i.extracted_vendor_name ILIKE :search ESCAPE '\\' "
                + "OR v.legal_name ILIKE :search ESCAPE '\\' OR v.display_name ILIKE :search ESCAPE '\\')";
    }

    /** {@code like} is an already-escaped %term% pattern (or null); {@code newestFirst} selects a fixed ORDER BY. */
    long countRecent(DashboardFilter f, String like) {
        String sql = "SELECT count(*) FROM invoices i LEFT JOIN vendors v ON v.id = i.vendor_id WHERE " + where(f)
                + (like != null ? searchClause() : "");
        MapSqlParameterSource p = params(f);
        if (like != null) {
            p.addValue("search", like);
        }
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0 : n;
    }

    List<RecentInvoice> recent(DashboardFilter f, String like, boolean newestFirst, int size, long offset) {
        String dir = newestFirst ? "DESC" : "ASC"; // whitelisted, never user text
        String sql = "SELECT i.id, i.invoice_number, COALESCE(v.display_name, v.legal_name, i.extracted_vendor_name) AS vendor_name, "
                + "i.total_amount, i.currency_code, i.processing_status, i.decision_status, i.created_at "
                + "FROM invoices i LEFT JOIN vendors v ON v.id = i.vendor_id WHERE " + where(f)
                + (like != null ? searchClause() : "")
                + " ORDER BY i.created_at " + dir + ", i.id " + dir + " LIMIT :size OFFSET :offset";
        MapSqlParameterSource p = params(f).addValue("size", size).addValue("offset", offset);
        if (like != null) {
            p.addValue("search", like);
        }
        return jdbc.query(sql, p, (rs, n) -> new RecentInvoice(rs.getLong("id"), rs.getString("invoice_number"),
                rs.getString("vendor_name"), rs.getBigDecimal("total_amount"), rs.getString("currency_code"),
                rs.getString("processing_status"), rs.getString("decision_status"), instant(rs, "created_at")));
    }

    // ------------------------------------------------------------------ filter options

    List<VendorOption> vendorOptions(int limit) {
        return jdbc.query("SELECT v.id, COALESCE(v.display_name, v.legal_name) AS name FROM vendors v "
                        + "ORDER BY lower(COALESCE(v.display_name, v.legal_name)), v.id LIMIT :limit",
                new MapSqlParameterSource("limit", limit), (rs, n) -> new VendorOption(rs.getLong("id"), rs.getString("name")));
    }

    // ------------------------------------------------------------------ helpers

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime odt = rs.getObject(column, OffsetDateTime.class);
        return odt == null ? null : odt.toInstant();
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Escapes LIKE wildcards so user text is always matched literally. */
    static String likePattern(String term) {
        String escaped = term.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

}
