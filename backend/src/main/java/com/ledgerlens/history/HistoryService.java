package com.ledgerlens.history;

import com.ledgerlens.dto.response.PageResponse;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.ProcessingRun;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.InvoiceProcessingStatus;
import com.ledgerlens.enums.ProcessingRunStatus;
import com.ledgerlens.history.HistoryDtos.InvoiceSummaryResponse;
import com.ledgerlens.history.HistoryDtos.ProcessingRunSummaryResponse;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.ProcessingRunRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only listings over the same tables the dashboard aggregates, so counts and rows always reconcile. */
@Service
public class HistoryService {

    private static final Set<String> INVOICE_SORTS = Set.of("createdAt", "invoiceDate", "totalAmount", "invoiceNumber");

    private final InvoiceRepository invoiceRepository;
    private final ProcessingRunRepository runRepository;

    public HistoryService(InvoiceRepository invoiceRepository, ProcessingRunRepository runRepository) {
        this.invoiceRepository = invoiceRepository;
        this.runRepository = runRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceSummaryResponse> listInvoices(String q, InvoiceProcessingStatus processingStatus,
                                                             InvoiceDecisionStatus decisionStatus, Long vendorId,
                                                             String sort, boolean ascending, int page, int size) {
        Specification<Invoice> spec = (root, query, cb) -> {
            boolean countQuery = query.getResultType() == Long.class || query.getResultType() == long.class;
            Join<?, ?> vendor = countQuery ? root.join("vendor", JoinType.LEFT) : (Join<?, ?>) root.fetch("vendor", JoinType.LEFT);
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.<String>get("invoiceNumber"), "")), like),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("extractedVendorName"), "")), like),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("sourceFileName"), "")), like),
                        cb.like(cb.lower(cb.coalesce(vendor.<String>get("legalName"), "")), like)));
            }
            if (processingStatus != null) {
                p.add(cb.equal(root.get("processingStatus"), processingStatus));
            }
            if (decisionStatus != null) {
                p.add(cb.equal(root.get("decisionStatus"), decisionStatus));
            }
            if (vendorId != null) {
                p.add(cb.equal(vendor.get("id"), vendorId));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        String sortProperty = sort != null && INVOICE_SORTS.contains(sort) ? sort : "createdAt";
        Sort.Order primary = ascending ? Sort.Order.asc(sortProperty) : Sort.Order.desc(sortProperty);
        Page<Invoice> result = invoiceRepository.findAll(spec, PageRequest.of(page, size, Sort.by(primary, Sort.Order.desc("id"))));

        Map<Long, String> failures = new HashMap<>();
        List<Long> failedIds = result.getContent().stream()
                .filter(i -> i.getProcessingStatus() == InvoiceProcessingStatus.FAILED).map(Invoice::getId).toList();
        for (Long id : failedIds) {
            runRepository.findFirstByInvoiceIdOrderByRunNumberDesc(id)
                    .map(ProcessingRun::getErrorCode).ifPresent(code -> failures.put(id, code));
        }
        return PageResponse.of(result.map(i -> new InvoiceSummaryResponse(
                i.getId(), i.getInvoiceNumber(),
                i.getVendor() != null ? i.getVendor().getId() : null,
                i.getVendor() != null ? i.getVendor().getLegalName() : i.getExtractedVendorName(),
                i.getInvoiceDate(), i.getCurrencyCode(), i.getTotalAmount(),
                i.getProcessingStatus().name(), i.getDecisionStatus().name(), i.getSourceFileName(),
                i.getCreatedAt(), failures.get(i.getId()))));
    }

    @Transactional(readOnly = true)
    public PageResponse<ProcessingRunSummaryResponse> listRuns(String q, ProcessingRunStatus status, int page, int size) {
        Specification<ProcessingRun> spec = (root, query, cb) -> {
            boolean countQuery = query.getResultType() == Long.class || query.getResultType() == long.class;
            Join<?, ?> invoice = countQuery ? root.join("invoice", JoinType.INNER) : (Join<?, ?>) root.fetch("invoice", JoinType.INNER);
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                p.add(cb.like(cb.lower(invoice.<String>get("sourceFileName")), "%" + q.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        return PageResponse.of(runRepository
                .findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))))
                .map(r -> new ProcessingRunSummaryResponse(r.getId(), r.getInvoice().getId(), r.getRunNumber(),
                        r.getInvoice().getSourceFileName(), r.getStatus().name(), r.getCurrentStage(),
                        r.getStartedAt(), r.getCompletedAt(), r.getCreatedAt(), r.getErrorCode())));
    }
}
