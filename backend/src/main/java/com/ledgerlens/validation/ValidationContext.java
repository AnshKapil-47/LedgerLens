package com.ledgerlens.validation;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtraction;
import com.ledgerlens.entity.InvoicePoMatch;
import java.util.List;

/**
 * Read-only inputs shared by the validators for one evaluation.
 *
 * @param activeMatches persisted header matches that are not REJECTED (SUGGESTED or CONFIRMED)
 */
public record ValidationContext(Invoice invoice, InvoiceExtraction extraction, List<InvoicePoMatch> activeMatches) {
}
