package com.ledgerlens.validation;

import com.ledgerlens.dto.response.ValidationResponse;
import com.ledgerlens.dto.response.ValidationResponse.CheckDto;
import com.ledgerlens.dto.response.ValidationResponse.Summary;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtraction;
import com.ledgerlens.entity.InvoicePoMatch;
import com.ledgerlens.entity.ProcessingRun;
import com.ledgerlens.entity.ValidationCheck;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.ExtractionStatus;
import com.ledgerlens.enums.MatchStatus;
import com.ledgerlens.enums.ReviewActionType;
import com.ledgerlens.enums.ValidationResult;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.InvoiceExtractionRepository;
import com.ledgerlens.repository.InvoicePoMatchRepository;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.ProcessingRunRepository;
import com.ledgerlens.repository.ReviewActionRepository;
import com.ledgerlens.repository.PurchaseOrderRepository;
import com.ledgerlens.repository.ValidationCheckRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates Phase 5: runs every validator, persists checks (update-or-insert per run and check code),
 * applies the decision to the invoice and writes an audit event, all in one transaction.
 */
@Service
public class InvoiceValidationService {

    static final String AUDIT_EVENT_TYPE = "VALIDATION_DECISION_EVALUATED";
    private static final String MATCHING_EVENT_TYPE = "PO_MATCHING_EXECUTED";

    private final InvoiceRepository invoiceRepository;
    private final ProcessingRunRepository processingRunRepository;
    private final InvoiceExtractionRepository extractionRepository;
    private final InvoicePoMatchRepository poMatchRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ReviewActionRepository reviewActionRepository;
    private final ValidationCheckRepository checkRepository;
    private final AuditEventRepository auditEventRepository;
    private final DuplicateInvoiceDetector duplicateDetector;
    private final VendorAndPurchaseOrderValidator vendorPoValidator;
    private final FinancialCalculationValidator financialValidator;
    private final TaxValidationService taxValidator;
    private final PurchaseOrderFinancialValidator poFinancialValidator;
    private final InvoiceDecisionEngine decisionEngine;

    public InvoiceValidationService(
            InvoiceRepository invoiceRepository,
            ProcessingRunRepository processingRunRepository,
            InvoiceExtractionRepository extractionRepository,
            InvoicePoMatchRepository poMatchRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            ReviewActionRepository reviewActionRepository,
            ValidationCheckRepository checkRepository,
            AuditEventRepository auditEventRepository,
            DuplicateInvoiceDetector duplicateDetector,
            VendorAndPurchaseOrderValidator vendorPoValidator,
            FinancialCalculationValidator financialValidator,
            TaxValidationService taxValidator,
            PurchaseOrderFinancialValidator poFinancialValidator,
            InvoiceDecisionEngine decisionEngine
    ) {
        this.invoiceRepository = invoiceRepository;
        this.processingRunRepository = processingRunRepository;
        this.extractionRepository = extractionRepository;
        this.poMatchRepository = poMatchRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.reviewActionRepository = reviewActionRepository;
        this.checkRepository = checkRepository;
        this.auditEventRepository = auditEventRepository;
        this.duplicateDetector = duplicateDetector;
        this.vendorPoValidator = vendorPoValidator;
        this.financialValidator = financialValidator;
        this.taxValidator = taxValidator;
        this.poFinancialValidator = poFinancialValidator;
        this.decisionEngine = decisionEngine;
    }

    @Transactional
    public ValidationResponse executeValidation(Long invoiceId) {
        Invoice invoice = findInvoice(invoiceId);
        // A human final decision (approve/reject/override) must not be silently replaced by a re-evaluation.
        if (reviewActionRepository.existsByInvoiceIdAndActionTypeIn(invoiceId,
                List.of(ReviewActionType.APPROVED, ReviewActionType.REJECTED, ReviewActionType.OVERRIDDEN))) {
            throw new ApplicationException("REVIEW_FINALIZED",
                    "A reviewer has already decided this invoice; validation can no longer change its decision",
                    HttpStatus.CONFLICT);
        }
        ProcessingRun run =processingRunRepository.findFirstByInvoiceIdOrderByRunNumberDesc(invoiceId)
                .orElseThrow(() -> new ApplicationException("EXTRACTION_REQUIRED",
                        "Invoice has no processing run; extraction must be completed before validation", HttpStatus.CONFLICT));
        InvoiceExtraction extraction = extractionRepository.findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(invoiceId)
                .orElseThrow(() -> new ApplicationException("EXTRACTION_REQUIRED",
                        "Invoice extraction must be completed before validation", HttpStatus.CONFLICT));
        if (extraction.getExtractionStatus() != ExtractionStatus.COMPLETED
                && extraction.getExtractionStatus() != ExtractionStatus.PARTIAL) {
            throw new ApplicationException("EXTRACTION_NOT_READY",
                    "Invoice extraction is in status " + extraction.getExtractionStatus() + "; cannot run validation",
                    HttpStatus.CONFLICT);
        }
        boolean matchingRan = auditEventRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc("INVOICE", invoiceId)
                .stream().anyMatch(e -> MATCHING_EVENT_TYPE.equals(e.getEventType()));
        if (!matchingRan) {
            throw new ApplicationException("MATCHING_REQUIRED",
                    "Purchase order matching must be executed before validation", HttpStatus.CONFLICT);
        }

        List<InvoicePoMatch> activeMatches = poMatchRepository.findByInvoiceId(invoiceId).stream()
                .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED).toList();
        // Serialize validations that draw on the same PO balance: lock the matched POs (ascending id, so
        // concurrent multi-PO validations cannot deadlock) BEFORE any consumption is read. A second transaction
        // waits here until the first commits, then every query below sees that committed decision (READ COMMITTED).
        List<Long> poIds = activeMatches.stream().map(m -> m.getPurchaseOrder().getId()).distinct().sorted().toList();
        if (!poIds.isEmpty()) {
            purchaseOrderRepository.lockByIdsOrderedById(poIds);
        }

        ValidationContext ctx = new ValidationContext(invoice, extraction, activeMatches);

        List<CheckOutcome> outcomes = new ArrayList<>();
        outcomes.addAll(duplicateDetector.detect(invoice));
        outcomes.addAll(vendorPoValidator.validate(ctx));
        outcomes.addAll(financialValidator.validate(invoice));
        outcomes.add(taxValidator.validate(invoice));
        outcomes.addAll(poFinancialValidator.validate(ctx));

        InvoiceDecisionEngine.Decision decision = decisionEngine.decide(outcomes);

        upsertChecks(run, outcomes);
        invoice.setDecisionStatus(decision.status());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("decision", decision.status().name());
        payload.put("reasons", decision.reasons());
        payload.put("processingRunId", run.getId());
        payload.put("passed", count(outcomes, ValidationResult.PASSED));
        payload.put("failed", count(outcomes, ValidationResult.FAILED));
        payload.put("warnings", count(outcomes, ValidationResult.WARNING));
        payload.put("skipped", count(outcomes, ValidationResult.SKIPPED));
        payload.put("failedCodes", outcomes.stream().filter(o -> o.result() == ValidationResult.FAILED)
                .map(CheckOutcome::code).toList());
        AuditEvent event = auditEventRepository.save(new AuditEvent(AUDIT_EVENT_TYPE, "INVOICE", invoiceId,
                AuditActorType.SYSTEM, "validation-decision-engine", payload));

        return buildResponse(invoiceId, run.getId(), decision.status().name(), decision.reasons(),
                event.getOccurredAt(), checkRepository.findByProcessingRunId(run.getId()));
    }

    @Transactional(readOnly = true)
    public ValidationResponse getValidation(Long invoiceId) {
        findInvoice(invoiceId);
        AuditEvent event = auditEventRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc("INVOICE", invoiceId)
                .stream().filter(e -> AUDIT_EVENT_TYPE.equals(e.getEventType())).findFirst()
                .orElseThrow(() -> new ApplicationException("VALIDATION_NOT_FOUND",
                        "No validation has been executed for invoice " + invoiceId, HttpStatus.NOT_FOUND));
        Map<String, Object> payload = event.getEventPayload();
        Long runId = ((Number) payload.get("processingRunId")).longValue();
        List<String> reasons = new ArrayList<>();
        if (payload.get("reasons") instanceof List<?> raw) {
            raw.forEach(r -> reasons.add(String.valueOf(r)));
        }
        return buildResponse(invoiceId, runId, String.valueOf(payload.get("decision")), reasons,
                event.getOccurredAt(), checkRepository.findByProcessingRunId(runId));
    }

    private void upsertChecks(ProcessingRun run, List<CheckOutcome> outcomes) {
        Map<String, ValidationCheck> existing = new HashMap<>();
        for (ValidationCheck c : checkRepository.findByProcessingRunId(run.getId())) {
            existing.put(c.getCheckCode(), c);
        }
        for (CheckOutcome o : outcomes) {
            ValidationCheck check = existing.get(o.code());
            if (check == null) {
                check = new ValidationCheck(run, o.code(), o.name(), o.result(), o.severity());
            } else {
                check.setCheckName(o.name());
                check.setResult(o.result());
                check.setSeverity(o.severity());
            }
            check.setExpectedValue(MoneyUtils.clip(o.expected()));
            check.setActualValue(MoneyUtils.clip(o.actual()));
            check.setMessage(o.message());
            check.setEvidence(o.evidence());
            checkRepository.save(check);
        }
        checkRepository.flush();
    }

    private ValidationResponse buildResponse(Long invoiceId, Long runId, String decision, List<String> reasons,
                                             java.time.Instant evaluatedAt, List<ValidationCheck> checks) {
        List<ValidationCheck> sorted = checks.stream().sorted(Comparator.comparing(ValidationCheck::getId)).toList();
        List<CheckDto> passed = new ArrayList<>();
        List<CheckDto> failed = new ArrayList<>();
        List<CheckDto> warnings = new ArrayList<>();
        List<CheckDto> skipped = new ArrayList<>();
        for (ValidationCheck c : sorted) {
            CheckDto dto = new CheckDto(c.getCheckCode(), c.getCheckName(), c.getResult().name(), c.getSeverity().name(),
                    c.getExpectedValue(), c.getActualValue(), c.getMessage(), c.getEvidence());
            switch (c.getResult()) {
                case PASSED -> passed.add(dto);
                case FAILED -> failed.add(dto);
                case WARNING -> warnings.add(dto);
                case SKIPPED -> skipped.add(dto);
            }
        }
        return new ValidationResponse(invoiceId, runId, decision, reasons, evaluatedAt,
                new Summary(passed.size(), failed.size(), warnings.size(), skipped.size()),
                passed, failed, warnings, skipped);
    }

    private static long count(List<CheckOutcome> outcomes, ValidationResult result) {
        return outcomes.stream().filter(o -> o.result() == result).count();
    }

    private Invoice findInvoice(Long invoiceId) {
        return invoiceRepository.findById(invoiceId).orElseThrow(() ->
                new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));
    }
}
