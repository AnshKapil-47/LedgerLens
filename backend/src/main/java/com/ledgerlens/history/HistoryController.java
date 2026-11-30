package com.ledgerlens.history;

import com.ledgerlens.dto.response.PageResponse;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.InvoiceProcessingStatus;
import com.ledgerlens.enums.ProcessingRunStatus;
import com.ledgerlens.history.HistoryDtos.InvoiceSummaryResponse;
import com.ledgerlens.history.HistoryDtos.ProcessingRunSummaryResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    /** Invoice history. Every persisted invoice is listed, including failed ones; filters narrow, never hide by default. */
    @GetMapping("/invoices")
    public PageResponse<InvoiceSummaryResponse> listInvoices(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) InvoiceProcessingStatus processingStatus,
            @RequestParam(required = false) InvoiceDecisionStatus decisionStatus,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "desc") String direction,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return historyService.listInvoices(q, processingStatus, decisionStatus, vendorId, sort,
                "asc".equalsIgnoreCase(direction), Math.max(0, page), Math.max(1, Math.min(size, 100)));
    }

    @GetMapping("/processing-runs")
    public PageResponse<ProcessingRunSummaryResponse> listRuns(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ProcessingRunStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return historyService.listRuns(q, status, Math.max(0, page), Math.max(1, Math.min(size, 100)));
    }
}
