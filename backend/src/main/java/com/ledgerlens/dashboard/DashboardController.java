package com.ledgerlens.dashboard;

import com.ledgerlens.dashboard.DashboardDtos.DecisionAnalyticsResponse;
import com.ledgerlens.dashboard.DashboardDtos.ExceptionsResponse;
import com.ledgerlens.dashboard.DashboardDtos.ProcessingAnalyticsResponse;
import com.ledgerlens.dashboard.DashboardDtos.RecentInvoicesResponse;
import com.ledgerlens.dashboard.DashboardDtos.SummaryResponse;
import com.ledgerlens.dashboard.DashboardDtos.TrendsResponse;
import com.ledgerlens.dashboard.DashboardDtos.VendorOption;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only dashboard APIs. Any authenticated user (ADMIN or REVIEWER) may call them (SecurityConfig requires
 * authentication for everything outside the public list). Filters: from, to (yyyy-MM-dd, inclusive, in the
 * configured timezone), vendorId, decisionStatus.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public ResponseEntity<SummaryResponse> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus) {
        return ResponseEntity.ok(service.summary(from, to, vendorId, decisionStatus));
    }

    @GetMapping("/decision-analytics")
    public ResponseEntity<DecisionAnalyticsResponse> decisionAnalytics(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus) {
        return ResponseEntity.ok(service.decisionAnalytics(from, to, vendorId, decisionStatus));
    }

    @GetMapping("/invoice-trends")
    public ResponseEntity<TrendsResponse> trends(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus) {
        return ResponseEntity.ok(service.trends(from, to, vendorId, decisionStatus));
    }

    @GetMapping("/processing-analytics")
    public ResponseEntity<ProcessingAnalyticsResponse> processing(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus) {
        return ResponseEntity.ok(service.processing(from, to, vendorId, decisionStatus));
    }

    @GetMapping("/exceptions")
    public ResponseEntity<ExceptionsResponse> exceptions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus) {
        return ResponseEntity.ok(service.exceptions(from, to, vendorId, decisionStatus));
    }

    @GetMapping("/recent-invoices")
    public ResponseEntity<RecentInvoicesResponse> recent(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus,
            @RequestParam(required = false) String search,
            @RequestParam(required = false, defaultValue = "desc") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.recent(from, to, vendorId, decisionStatus, search, sort, page, size));
    }

    /** Read-only option list for the vendor filter dropdown. */
    @GetMapping("/vendors")
    public ResponseEntity<List<VendorOption>> vendors() {
        return ResponseEntity.ok(service.vendors());
    }
}
