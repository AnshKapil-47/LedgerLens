package com.ledgerlens.validation;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.enums.ValidationSeverity;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import com.ledgerlens.repository.InvoiceRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Duplicate detection against EARLIER invoices (lower id) only. This makes the outcome independent of
 * evaluation order: the original is never re-flagged as a duplicate of a later copy. Earlier invoices whose
 * processing FAILED are ignored (a failed upload is not an original). Nothing is deleted.
 */
@Service
public class DuplicateInvoiceDetector {

    private final InvoiceRepository invoiceRepository;

    public DuplicateInvoiceDetector(InvoiceRepository invoiceRepository) {
        this.invoiceRepository = invoiceRepository;
    }

    public List<CheckOutcome> detect(Invoice invoice) {
        return List.of(checkFileHash(invoice), checkInvoiceNumber(invoice));
    }

    private CheckOutcome checkFileHash(Invoice invoice) {
        String name = "Duplicate file (SHA-256)";
        List<Long> ids = invoiceRepository.findEarlierNonFailedByFileSha256(invoice.getFileSha256(), invoice.getId())
                .stream().map(Invoice::getId).toList();
        if (ids.isEmpty()) {
            return CheckOutcome.passed("DUPLICATE_FILE", name, "No earlier invoice with the same file hash", "none",
                    "No earlier invoice has the same file content.", CheckOutcome.evidenceOf("fileSha256", invoice.getFileSha256()));
        }
        return CheckOutcome.failed("DUPLICATE_FILE", name, ValidationSeverity.CRITICAL,
                "No earlier invoice with the same file hash", "Same file as invoice(s) " + ids,
                "Confirmed duplicate: identical file content already uploaded as invoice(s) " + ids + ".",
                CheckOutcome.evidenceOf("duplicateInvoiceIds", ids, "fileSha256", invoice.getFileSha256()));
    }

    private CheckOutcome checkInvoiceNumber(Invoice invoice) {
        String name = "Duplicate invoice number";
        String number = normalizedNumber(invoice);
        if (invoice.getVendor() == null || number == null) {
            return CheckOutcome.skipped("DUPLICATE_INVOICE_NUMBER", name, ValidationSeverity.ERROR,
                    "Duplicate check by invoice number needs a resolved vendor and an invoice number; "
                            + "it was not performed to avoid false positives.",
                    CheckOutcome.evidenceOf("vendorResolved", invoice.getVendor() != null, "invoiceNumberPresent", number != null));
        }

        List<Invoice> sameNumber = invoiceRepository.findEarlierByVendorAndNormalizedNumber(
                invoice.getVendor().getId(), number, invoice.getId());
        if (sameNumber.isEmpty()) {
            return CheckOutcome.passed("DUPLICATE_INVOICE_NUMBER", name, "No earlier invoice with this vendor and number", "none",
                    "No earlier invoice from this vendor has the same invoice number.",
                    CheckOutcome.evidenceOf("normalizedInvoiceNumber", number));
        }

        List<Long> confirmed = sameNumber.stream().filter(o -> sameFinancials(invoice, o)).map(Invoice::getId).toList();
        if (!confirmed.isEmpty()) {
            return CheckOutcome.failed("DUPLICATE_INVOICE_NUMBER", name, ValidationSeverity.CRITICAL,
                    "No earlier invoice with this vendor, number, currency and total", "Matches invoice(s) " + confirmed,
                    "Confirmed duplicate: same vendor, invoice number, currency and total as invoice(s) " + confirmed + ".",
                    CheckOutcome.evidenceOf("duplicateInvoiceIds", confirmed, "normalizedInvoiceNumber", number,
                            "currency", invoice.getCurrencyCode(), "total", MoneyUtils.str(invoice.getTotalAmount())));
        }

        List<Long> potential = sameNumber.stream().map(Invoice::getId).toList();
        return CheckOutcome.failed("DUPLICATE_INVOICE_NUMBER", name, ValidationSeverity.ERROR,
                "No earlier invoice with this vendor and number", "Same number as invoice(s) " + potential,
                "Potential duplicate: invoice number already used by invoice(s) " + potential
                        + " with a different amount or currency; manual review required.",
                CheckOutcome.evidenceOf("duplicateInvoiceIds", potential, "normalizedInvoiceNumber", number,
                        "currency", invoice.getCurrencyCode(), "total", MoneyUtils.str(invoice.getTotalAmount())));
    }

    private static boolean sameFinancials(Invoice a, Invoice b) {
        BigDecimal ta = a.getTotalAmount();
        BigDecimal tb = b.getTotalAmount();
        return ta != null && tb != null && ta.compareTo(tb) == 0
                && a.getCurrencyCode() != null && a.getCurrencyCode().equalsIgnoreCase(b.getCurrencyCode());
    }

    static String normalizedNumber(Invoice invoice) {
        // Same rule that populates normalized_invoice_number; also covers a current invoice whose column is NULL.
        String fromNumber = MatchingNormalizationUtils.normalizeInvoiceNumber(invoice.getInvoiceNumber());
        if (fromNumber != null) {
            return fromNumber;
        }
        String stored = invoice.getNormalizedInvoiceNumber();
        return stored == null || stored.isBlank() ? null : stored;
    }
}
