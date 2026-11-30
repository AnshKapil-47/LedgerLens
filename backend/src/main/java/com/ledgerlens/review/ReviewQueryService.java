package com.ledgerlens.review;

import com.ledgerlens.dto.response.MatchingResponse;
import com.ledgerlens.dto.response.ValidationResponse;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceFieldCorrection;
import com.ledgerlens.entity.ReviewAction;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.ReviewActionType;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.extraction.InvoiceExtractionService;
import com.ledgerlens.matching.PurchaseOrderMatchingService;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.InvoiceExtractionRepository;
import com.ledgerlens.repository.InvoiceFieldCorrectionRepository;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.ReviewActionRepository;
import com.ledgerlens.review.ReviewDtos.CorrectionDto;
import com.ledgerlens.review.ReviewDtos.HistoryItem;
import com.ledgerlens.review.ReviewDtos.QueueItem;
import com.ledgerlens.review.ReviewDtos.QueuePage;
import com.ledgerlens.review.ReviewDtos.ReviewDetailResponse;
import com.ledgerlens.review.ReviewDtos.VendorInfo;
import com.ledgerlens.validation.InvoiceValidationService;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the review workflow: queue, combined review view and history. DTOs only. */
@Service
public class ReviewQueryService {

    static final String VALIDATION_EVENT = "VALIDATION_DECISION_EVALUATED";

    private final InvoiceRepository invoiceRepository;
    private final ReviewActionRepository reviewActionRepository;
    private final InvoiceFieldCorrectionRepository correctionRepository;
    private final AuditEventRepository auditEventRepository;
    private final InvoiceExtractionRepository extractionRepository;
    private final InvoiceExtractionService extractionService;
    private final PurchaseOrderMatchingService matchingService;
    private final InvoiceValidationService validationService;

    public ReviewQueryService(InvoiceRepository invoiceRepository, ReviewActionRepository reviewActionRepository,
                              InvoiceFieldCorrectionRepository correctionRepository, AuditEventRepository auditEventRepository,
                              InvoiceExtractionRepository extractionRepository,
                              InvoiceExtractionService extractionService, PurchaseOrderMatchingService matchingService,
                              InvoiceValidationService validationService) {
        this.invoiceRepository = invoiceRepository;
        this.reviewActionRepository = reviewActionRepository;
        this.correctionRepository = correctionRepository;
        this.auditEventRepository = auditEventRepository;
        this.extractionRepository = extractionRepository;
        this.extractionService = extractionService;
        this.matchingService = matchingService;
        this.validationService = validationService;
    }

    @Transactional(readOnly = true)
    public QueuePage queue(InvoiceDecisionStatus decision, String search, int page, int size, boolean newestFirst) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        Sort sort = Sort.by(newestFirst ? Sort.Direction.DESC : Sort.Direction.ASC, "createdAt")
                .and(Sort.by(Sort.Direction.DESC, "id"));

        Specification<Invoice> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            // The page query fetch-joins the vendor (one SQL statement instead of one lazy load per row). The COUNT
            // query used for paging cannot fetch, so it uses a plain join.
            boolean countQuery = Long.class.equals(query.getResultType()) || long.class.equals(query.getResultType());
            Join<Invoice, Vendor> vendor = countQuery
                    ? root.join("vendor", JoinType.LEFT)
                    : asJoin(root.fetch("vendor", JoinType.LEFT)); // Hibernate's fetch IS a join and can be filtered on
            if (decision != null) {
                predicates.add(cb.equal(root.get("decisionStatus"), decision));
            }
            if (search != null && !search.isBlank()) {
                String like = "%" + search.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.<String>get("invoiceNumber"), "")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("extractedVendorName"), "")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(vendor.<String>get("legalName"), "")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(vendor.<String>get("displayName"), "")), like, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Invoice> result = invoiceRepository.findAll(spec, PageRequest.of(safePage, safeSize, sort));
        List<QueueItem> items = result.getContent().stream().map(this::toQueueItem).toList();
        return new QueuePage(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(),
                invoiceRepository.countByDecisionStatus(InvoiceDecisionStatus.PENDING_REVIEW));
    }

    @Transactional(readOnly = true)
    public ReviewDetailResponse getReview(Long invoiceId) {
        Invoice invoice = findInvoice(invoiceId);
        Optional<AuditEvent> validationEvent = latestValidationEvent(invoiceId);

        // Only call collaborators when their data exists: a thrown 404 inside this shared transaction would
        // mark it rollback-only.
        var extraction = extractionRepository.findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(invoiceId).isPresent()
                ? extractionService.getLatestExtraction(invoiceId) : null;
        MatchingResponse matching = matchingService.getMatches(invoiceId);
        ValidationResponse validation = validationEvent.isPresent() ? validationService.getValidation(invoiceId) : null;

        List<CorrectionDto> corrections = correctionRepository.findByInvoiceIdOrderByCorrectedAtDescIdDesc(invoiceId)
                .stream().map(ReviewQueryService::toDto).toList();

        return new ReviewDetailResponse(
                extractionService.getInvoiceDetails(invoiceId),
                toVendorInfo(invoice.getVendor()),
                extraction,
                "/api/v1/invoices/" + invoiceId + "/document",
                matching,
                validation,
                invoice.getDecisionStatus().name(),
                validationEvent.map(e -> String.valueOf(e.getEventPayload().get("decision"))).orElse(null),
                requiresRevalidation(invoiceId),
                corrections,
                history(invoiceId));
    }

    @Transactional(readOnly = true)
    public List<HistoryItem> getHistory(Long invoiceId) {
        findInvoice(invoiceId);
        return history(invoiceId);
    }

    @SuppressWarnings("unchecked")
    private static Join<Invoice, Vendor> asJoin(Object fetch) {
        return (Join<Invoice, Vendor>) fetch;
    }

    // ----- shared helpers (also used by the workflow service) -----

    Optional<AuditEvent> latestValidationEvent(Long invoiceId) {
        return auditEventRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc("INVOICE", invoiceId).stream()
                .filter(e -> VALIDATION_EVENT.equals(e.getEventType())).findFirst();
    }

    /**
     * Documented re-evaluation mechanism: validation is stale when the latest FIELD_CORRECTED action is not older
     * than the latest validation evaluation (or no evaluation exists). No flag is stored, so it cannot drift.
     */
    boolean requiresRevalidation(Long invoiceId) {
        Optional<ReviewAction> lastCorrection = reviewActionRepository
                .findFirstByInvoiceIdAndActionTypeOrderByCreatedAtDescIdDesc(invoiceId, ReviewActionType.FIELD_CORRECTED);
        if (lastCorrection.isEmpty()) {
            return false;
        }
        Optional<AuditEvent> validation = latestValidationEvent(invoiceId);
        return validation.isEmpty() || !lastCorrection.get().getCreatedAt().isBefore(validation.get().getOccurredAt());
    }

    private List<HistoryItem> history(Long invoiceId) {
        List<ReviewAction> actions = reviewActionRepository.findByInvoiceIdOrderByCreatedAtDescIdDesc(invoiceId);
        Map<Long, List<CorrectionDto>> byAction = correctionRepository.findByInvoiceIdOrderByCorrectedAtDescIdDesc(invoiceId)
                .stream().filter(c -> c.getReviewActionId() != null)
                .collect(Collectors.groupingBy(InvoiceFieldCorrection::getReviewActionId,
                        Collectors.mapping(ReviewQueryService::toDto, Collectors.toList())));
        return actions.stream().map(a -> {
            Map<String, Object> d = a.getActionDetails() == null ? Map.of() : a.getActionDetails();
            return new HistoryItem(a.getId(), a.getActionType().name(), a.getReviewerUserId(), a.getReviewerName(),
                    a.getReviewerReference() != null ? a.getReviewerReference() : a.getReviewerName(),
                    text(d.get("previousDecision")), text(d.get("newDecision")), text(d.get("automatedDecision")),
                    a.getComments(), byAction.getOrDefault(a.getId(), List.of()), a.getCreatedAt());
        }).toList();
    }

    private QueueItem toQueueItem(Invoice i) {
        Vendor v = i.getVendor();
        String vendorName = v != null ? (v.getDisplayName() != null ? v.getDisplayName() : v.getLegalName()) : i.getExtractedVendorName();
        return new QueueItem(i.getId(), i.getInvoiceNumber(), vendorName, i.getTotalAmount(), i.getCurrencyCode(),
                i.getProcessingStatus().name(), i.getDecisionStatus().name(), i.getCreatedAt());
    }

    private static VendorInfo toVendorInfo(Vendor v) {
        return v == null ? null : new VendorInfo(v.getId(), v.getVendorCode(), v.getLegalName(), v.getDisplayName(), v.getStatus().name());
    }

    static CorrectionDto toDto(InvoiceFieldCorrection c) {
        return new CorrectionDto(c.getId(), c.getFieldName(), c.getInvoiceItemId(), c.getOriginalValue(),
                c.getCorrectedValue(), c.getReason(), c.getCorrectedByUserId(), c.getCorrectedAt());
    }

    private static String text(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private Invoice findInvoice(Long invoiceId) {
        return invoiceRepository.findById(invoiceId).orElseThrow(() ->
                new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));
    }
}
