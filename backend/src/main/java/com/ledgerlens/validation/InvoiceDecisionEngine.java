package com.ledgerlens.validation;

import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.ValidationResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Deterministic decision from validation outcomes. Precedence (first match wins):
 * <ol>
 *   <li>REJECTED - any FAILED check with CRITICAL severity (confirmed duplicate, blocked vendor, cancelled PO).
 *       Successful checks can never override it.</li>
 *   <li>PENDING_REVIEW - any FAILED check, any SKIPPED check with ERROR/CRITICAL severity (critical data
 *       missing), or any mandatory check that is not PASSED.</li>
 *   <li>APPROVED - every mandatory check PASSED and nothing blocks approval.</li>
 * </ol>
 * APPROVED only means the automated checks passed; it triggers no payment.
 */
@Component
public class InvoiceDecisionEngine {

    /** Checks that must be PASSED (not merely absent or skipped) for automatic approval. */
    static final Set<String> MANDATORY = Set.of(
            "DUPLICATE_FILE", "DUPLICATE_INVOICE_NUMBER", "VENDOR_STATUS", "PO_MATCH", "PO_STATUS",
            "CRITICAL_FIELDS", "INVOICE_TOTAL", "PO_REMAINING_AMOUNT");

    public record Decision(InvoiceDecisionStatus status, List<String> reasons) {
    }

    public Decision decide(List<CheckOutcome> outcomes) {
        List<String> hard = outcomes.stream().filter(CheckOutcome::isHardFailure)
                .map(o -> o.code() + ": " + o.message()).toList();
        if (!hard.isEmpty()) {
            return new Decision(InvoiceDecisionStatus.REJECTED, hard);
        }

        List<String> review = new ArrayList<>();
        for (CheckOutcome o : outcomes) {
            if (o.blocksApproval()) {
                review.add(o.code() + ": " + o.message());
            }
        }
        for (String code : MANDATORY) {
            boolean passed = outcomes.stream().anyMatch(o -> o.code().equals(code) && o.result() == ValidationResult.PASSED);
            boolean alreadyListed = review.stream().anyMatch(r -> r.startsWith(code + ":"));
            if (!passed && !alreadyListed) {
                review.add(code + ": mandatory check did not pass.");
            }
        }
        if (!review.isEmpty()) {
            return new Decision(InvoiceDecisionStatus.PENDING_REVIEW, review);
        }
        return new Decision(InvoiceDecisionStatus.APPROVED, List.of("All mandatory validation checks passed."));
    }
}
