package com.ledgerlens.review;

import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceFieldCorrection;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.entity.ReviewAction;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.ExtractionStatus;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.ReviewActionType;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.InvoiceExtractionRepository;
import com.ledgerlens.repository.InvoiceFieldCorrectionRepository;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.ProcessingRunRepository;
import com.ledgerlens.repository.ReviewActionRepository;
import com.ledgerlens.review.ReviewDtos.CorrectionRequest;
import com.ledgerlens.review.ReviewDtos.CorrectionResponse;
import com.ledgerlens.review.ReviewDtos.DecisionResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Write side of the review workflow. Every action runs in ONE transaction under a row lock on the invoice.
 * Because LedgerLens is a public showcase without user accounts, actions are recorded under "Public Demo Visitor".
 */
@Service
public class ReviewWorkflowService {

    public static final String PUBLIC_ACTOR_NAME = "Public Demo Visitor";
    public static final String PUBLIC_ACTOR_REF = "public-demo";

    private final InvoiceRepository invoiceRepository;
    private final ReviewActionRepository reviewActionRepository;
    private final InvoiceFieldCorrectionRepository correctionRepository;
    private final AuditEventRepository auditEventRepository;
    private final InvoiceExtractionRepository extractionRepository;
    private final ProcessingRunRepository processingRunRepository;
    private final FieldCorrectionApplier fieldApplier;
    private final ReviewQueryService queryService;

    public ReviewWorkflowService(InvoiceRepository invoiceRepository, ReviewActionRepository reviewActionRepository,
                                 InvoiceFieldCorrectionRepository correctionRepository, AuditEventRepository auditEventRepository,
                                 InvoiceExtractionRepository extractionRepository, ProcessingRunRepository processingRunRepository,
                                 FieldCorrectionApplier fieldApplier, ReviewQueryService queryService) {
        this.invoiceRepository = invoiceRepository;
        this.reviewActionRepository = reviewActionRepository;
        this.correctionRepository = correctionRepository;
        this.auditEventRepository = auditEventRepository;
        this.extractionRepository = extractionRepository;
        this.processingRunRepository = processingRunRepository;
        this.fieldApplier = fieldApplier;
        this.queryService = queryService;
    }

    @Transactional
    public CorrectionResponse correctField(Long invoiceId, CorrectionRequest request) {
        Invoice invoice = lockInvoice(invoiceId);
        if (invoice.getDecisionStatus() != InvoiceDecisionStatus.PENDING_REVIEW) {
            throw invalidState("Fields can only be corrected while the invoice is PENDING_REVIEW (current: "
                    + invoice.getDecisionStatus() + ")");
        }
        String reason = request.reason().trim();
        if (reason.isEmpty()) {
            throw new ApplicationException("VALIDATION_ERROR", "A correction reason is required", HttpStatus.BAD_REQUEST);
        }

        InvoiceItem item = null;
        if (request.invoiceItemId() != null) {
            item = invoice.getItems().stream().filter(i -> i.getId().equals(request.invoiceItemId())).findFirst()
                    .orElseThrow(() -> new ApplicationException("INVOICE_ITEM_NOT_FOUND",
                            "Invoice item " + request.invoiceItemId() + " does not belong to invoice " + invoiceId,
                            HttpStatus.NOT_FOUND));
        } else if (FieldCorrectionApplier.LINE_FIELDS.contains(request.fieldName())
                && !FieldCorrectionApplier.HEADER_FIELDS.contains(request.fieldName())) {
            throw new ApplicationException("VALIDATION_ERROR", "invoiceItemId is required for line-item fields", HttpStatus.BAD_REQUEST);
        }

        FieldCorrectionApplier.Change change = fieldApplier.apply(invoice, item, request.fieldName(), request.correctedValue());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldName", request.fieldName());
        details.put("invoiceItemId", request.invoiceItemId() == null ? null : String.valueOf(request.invoiceItemId()));
        details.put("originalValue", change.original());
        details.put("correctedValue", change.corrected());
        details.put("previousDecision", InvoiceDecisionStatus.PENDING_REVIEW.name());
        details.put("newDecision", InvoiceDecisionStatus.PENDING_REVIEW.name());
        ReviewAction action = saveAction(invoice, ReviewActionType.FIELD_CORRECTED, reason, details);

        InvoiceFieldCorrection saved = correctionRepository.saveAndFlush(new InvoiceFieldCorrection(invoiceId,
                request.invoiceItemId(), request.fieldName(), change.original(), change.corrected(), reason,
                null, action.getId()));

        Map<String, Object> payload = new LinkedHashMap<>(details);
        payload.put("reason", reason);
        payload.put("reviewActionId", action.getId());
        saveAudit("FIELD_CORRECTED", invoiceId, payload);

        invoiceRepository.flush();
        return new CorrectionResponse(ReviewQueryService.toDto(saved), invoice.getDecisionStatus().name(),
                queryService.requiresRevalidation(invoiceId));
    }

    @Transactional
    public DecisionResponse approve(Long invoiceId, String comment) {
        Invoice invoice = lockInvoice(invoiceId);
        requirePendingReview(invoice, "approved");
        requireExtractionAndValidationHistory(invoice);
        if (queryService.requiresRevalidation(invoiceId)) {
            throw new ApplicationException("REVALIDATION_REQUIRED",
                    "Fields were corrected after the last validation; re-run validation before approving", HttpStatus.CONFLICT);
        }
        return decide(invoice, InvoiceDecisionStatus.APPROVED, ReviewActionType.APPROVED, "REVIEW_APPROVED",
                blankToNull(comment));
    }

    @Transactional
    public DecisionResponse reject(Long invoiceId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApplicationException("VALIDATION_ERROR", "A rejection reason is required", HttpStatus.BAD_REQUEST);
        }
        Invoice invoice = lockInvoice(invoiceId);
        requirePendingReview(invoice, "rejected");
        requireExtractionAndValidationHistory(invoice);
        return decide(invoice, InvoiceDecisionStatus.REJECTED, ReviewActionType.REJECTED, "REVIEW_REJECTED",
                reason.trim());
    }

    @Transactional
    public DecisionResponse override(Long invoiceId, InvoiceDecisionStatus target, String reason) {
        if (target != InvoiceDecisionStatus.APPROVED && target != InvoiceDecisionStatus.REJECTED) {
            throw new ApplicationException("VALIDATION_ERROR", "Override target must be APPROVED or REJECTED", HttpStatus.BAD_REQUEST);
        }
        if (reason == null || reason.isBlank()) {
            throw new ApplicationException("VALIDATION_ERROR", "An override reason is required", HttpStatus.BAD_REQUEST);
        }
        Invoice invoice = lockInvoice(invoiceId);
        InvoiceDecisionStatus previous = invoice.getDecisionStatus();
        if (previous == InvoiceDecisionStatus.PENDING) {
            throw invalidState("The invoice has no decision yet; run validation before overriding");
        }
        if (previous == target) {
            throw invalidState("The invoice is already " + target);
        }
        return decide(invoice, target, ReviewActionType.OVERRIDDEN, "DECISION_OVERRIDDEN", reason.trim());
    }

    private DecisionResponse decide(Invoice invoice, InvoiceDecisionStatus newDecision, ReviewActionType type,
                                    String auditType, String comment) {
        InvoiceDecisionStatus previous = invoice.getDecisionStatus();
        String automated = queryService.latestValidationEvent(invoice.getId())
                .map(e -> String.valueOf(e.getEventPayload().get("decision"))).orElse(null);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousDecision", previous.name());
        details.put("newDecision", newDecision.name());
        details.put("automatedDecision", automated);

        invoice.setDecisionStatus(newDecision);
        ReviewAction action = saveAction(invoice, type, comment, details);

        Map<String, Object> payload = new LinkedHashMap<>(details);
        payload.put("comment", comment);
        payload.put("reviewActionId", action.getId());
        AuditEvent event = saveAudit(auditType, invoice.getId(), payload);

        invoiceRepository.flush();
        return new DecisionResponse(invoice.getId(), previous.name(), newDecision.name(), type.name(), action.getId(),
                PUBLIC_ACTOR_NAME, event.getOccurredAt());
    }

    private ReviewAction saveAction(Invoice invoice, ReviewActionType type, String comment, Map<String, Object> details) {
        ReviewAction action = new ReviewAction(invoice, type, PUBLIC_ACTOR_NAME);
        action.setReviewerReference(PUBLIC_ACTOR_REF);
        action.setReviewerUserId(null);
        action.setComments(comment);
        action.setActionDetails(details);
        processingRunRepository.findFirstByInvoiceIdOrderByRunNumberDesc(invoice.getId()).ifPresent(action::setProcessingRun);
        return reviewActionRepository.saveAndFlush(action);
    }

    private AuditEvent saveAudit(String type, Long invoiceId, Map<String, Object> payload) {
        return auditEventRepository.save(new AuditEvent(type, "INVOICE", invoiceId,
                AuditActorType.REVIEWER, PUBLIC_ACTOR_REF, payload));
    }

    private Invoice lockInvoice(Long invoiceId) {
        return invoiceRepository.findByIdForUpdate(invoiceId).orElseThrow(() ->
                new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));
    }

    private void requirePendingReview(Invoice invoice, String verb) {
        InvoiceDecisionStatus status = invoice.getDecisionStatus();
        if (status == InvoiceDecisionStatus.PENDING_REVIEW) {
            return;
        }
        String hint = switch (status) {
            case REJECTED -> "it is already REJECTED (automatically or by a reviewer)";
            case APPROVED -> "it is already APPROVED";
            default -> "it has not been validated yet";
        };
        throw invalidState("The invoice cannot be " + verb + ": " + hint);
    }

    private void requireExtractionAndValidationHistory(Invoice invoice) {
        boolean extractionOk = extractionRepository.findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(invoice.getId())
                .map(e -> e.getExtractionStatus() == ExtractionStatus.COMPLETED || e.getExtractionStatus() == ExtractionStatus.PARTIAL)
                .orElse(false);
        if (!extractionOk) {
            throw invalidState("The invoice has no completed extraction");
        }
        if (queryService.latestValidationEvent(invoice.getId()).isEmpty()) {
            throw invalidState("The invoice has no validation history; run validation first");
        }
    }

    private static ApplicationException invalidState(String message) {
        return new ApplicationException("INVALID_STATE_TRANSITION", message, HttpStatus.CONFLICT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
