package com.ledgerlens.validation;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtractionField;
import com.ledgerlens.entity.InvoicePoMatch;
import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.enums.PurchaseOrderStatus;
import com.ledgerlens.enums.ValidationSeverity;
import com.ledgerlens.enums.VendorStatus;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Vendor, purchase order and extraction-quality rules.
 *
 * <p>Policy: BLOCKED vendor and CANCELLED PO are hard rejections (CRITICAL). INACTIVE/PENDING vendor, any
 * other non-invoiceable PO status, unresolved or inconsistent matches and uncertain critical fields are
 * routed to review (ERROR). Phase 4 match statuses are only read, never modified.
 */
@Service
public class VendorAndPurchaseOrderValidator {

    private static final List<String> CRITICAL_FIELDS = List.of(
            "vendor_name", "invoice_number", "currency_code", "subtotal_amount", "tax_amount", "total_amount");

    public List<CheckOutcome> validate(ValidationContext ctx) {
        return List.of(checkVendor(ctx.invoice()), checkPoMatch(ctx), checkPoStatus(ctx), checkCriticalFields(ctx));
    }

    private CheckOutcome checkVendor(Invoice invoice) {
        String name = "Vendor identified and permitted to transact";
        Vendor vendor = invoice.getVendor();
        if (vendor == null) {
            return CheckOutcome.skipped("VENDOR_STATUS", name, ValidationSeverity.ERROR,
                    "Vendor is not resolved (missing, unknown or ambiguous); manual vendor selection required.",
                    CheckOutcome.evidenceOf("extractedVendorName", invoice.getExtractedVendorName()));
        }
        var evidence = CheckOutcome.evidenceOf("vendorId", vendor.getId(), "vendorCode", vendor.getVendorCode(),
                "vendorStatus", vendor.getStatus().name());
        return switch (vendor.getStatus()) {
            case ACTIVE -> CheckOutcome.passed("VENDOR_STATUS", name, VendorStatus.ACTIVE.name(), "ACTIVE",
                    "Vendor is active.", evidence);
            case BLOCKED -> CheckOutcome.failed("VENDOR_STATUS", name, ValidationSeverity.CRITICAL, "ACTIVE", "BLOCKED",
                    "Vendor is blocked; invoices from this vendor must not be approved.", evidence);
            case INACTIVE, PENDING -> CheckOutcome.failed("VENDOR_STATUS", name, ValidationSeverity.ERROR, "ACTIVE",
                    vendor.getStatus().name(), "Vendor status " + vendor.getStatus() + " does not permit automatic approval.", evidence);
        };
    }

    private CheckOutcome checkPoMatch(ValidationContext ctx) {
        String name = "Purchase order matched and owned by the vendor";
        Invoice invoice = ctx.invoice();
        List<InvoicePoMatch> matches = ctx.activeMatches();
        if (matches.isEmpty()) {
            return CheckOutcome.skipped("PO_MATCH", name, ValidationSeverity.ERROR,
                    "No active purchase order match; the PO reference is missing, unknown or ambiguous.",
                    CheckOutcome.evidenceOf("purchaseOrderReference", invoice.getPurchaseOrderReference()));
        }
        List<String> problems = new ArrayList<>();
        List<String> poNumbers = matches.stream().map(m -> m.getPurchaseOrder().getPoNumber()).toList();
        for (InvoicePoMatch m : matches) {
            PurchaseOrder po = m.getPurchaseOrder();
            if (invoice.getVendor() == null || !po.getVendor().getId().equals(invoice.getVendor().getId())) {
                problems.add("PO " + po.getPoNumber() + " does not belong to the invoice vendor");
            }
        }
        int referenced = MatchingNormalizationUtils.splitPoReferences(invoice.getPurchaseOrderReference()).size();
        if (referenced > matches.size()) {
            problems.add(referenced + " PO reference(s) on the invoice but only " + matches.size() + " matched");
        }
        var evidence = CheckOutcome.evidenceOf("matchedPoNumbers", poNumbers, "referencedCount", referenced,
                "matchStatuses", matches.stream().map(m -> m.getMatchStatus().name()).toList());
        if (problems.isEmpty()) {
            return CheckOutcome.passed("PO_MATCH", name, "All referenced POs matched for this vendor",
                    String.join(", ", poNumbers), "Purchase order match is unambiguous and belongs to the vendor.", evidence);
        }
        return CheckOutcome.failed("PO_MATCH", name, ValidationSeverity.ERROR, "All referenced POs matched for this vendor",
                String.join(", ", poNumbers), String.join("; ", problems) + ".", evidence);
    }

    private CheckOutcome checkPoStatus(ValidationContext ctx) {
        String name = "Purchase order permits invoicing";
        if (ctx.activeMatches().isEmpty()) {
            return CheckOutcome.skipped("PO_STATUS", name, ValidationSeverity.ERROR,
                    "No matched purchase order to check.", CheckOutcome.evidenceOf());
        }
        Map<String, String> statuses = ctx.activeMatches().stream().map(InvoicePoMatch::getPurchaseOrder)
                .collect(Collectors.toMap(PurchaseOrder::getPoNumber, po -> po.getStatus().name(), (a, b) -> a,
                        java.util.LinkedHashMap::new));
        List<String> cancelled = new ArrayList<>();
        List<String> notInvoiceable = new ArrayList<>();
        for (InvoicePoMatch m : ctx.activeMatches()) {
            PurchaseOrder po = m.getPurchaseOrder();
            if (po.getStatus() == PurchaseOrderStatus.CANCELLED) {
                cancelled.add(po.getPoNumber());
            } else if (po.getStatus() != PurchaseOrderStatus.ISSUED && po.getStatus() != PurchaseOrderStatus.PARTIALLY_INVOICED) {
                notInvoiceable.add(po.getPoNumber() + " (" + po.getStatus() + ")");
            }
        }
        var evidence = CheckOutcome.evidenceOf("poStatuses", statuses);
        String actual = statuses.toString();
        if (!cancelled.isEmpty()) {
            return CheckOutcome.failed("PO_STATUS", name, ValidationSeverity.CRITICAL, "ISSUED or PARTIALLY_INVOICED",
                    actual, "Purchase order cancelled: " + String.join(", ", cancelled) + ".", evidence);
        }
        if (!notInvoiceable.isEmpty()) {
            return CheckOutcome.failed("PO_STATUS", name, ValidationSeverity.ERROR, "ISSUED or PARTIALLY_INVOICED",
                    actual, "Purchase order status does not permit invoicing: " + String.join(", ", notInvoiceable) + ".", evidence);
        }
        return CheckOutcome.passed("PO_STATUS", name, "ISSUED or PARTIALLY_INVOICED", actual,
                "Matched purchase order(s) permit invoicing.", evidence);
    }

    private CheckOutcome checkCriticalFields(ValidationContext ctx) {
        String name = "Critical fields extracted with certainty";
        Invoice inv = ctx.invoice();
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("vendor_name", inv.getExtractedVendorName() != null || inv.getVendor() != null);
        values.put("invoice_number", inv.getInvoiceNumber() != null);
        values.put("currency_code", inv.getCurrencyCode() != null);
        values.put("subtotal_amount", inv.getSubtotalAmount() != null);
        values.put("tax_amount", inv.getTaxAmount() != null);
        values.put("total_amount", inv.getTotalAmount() != null);

        Map<String, ExtractionFieldStatus> statuses = new java.util.LinkedHashMap<>();
        for (InvoiceExtractionField f : ctx.extraction().getFields()) {
            statuses.put(f.getFieldName(), f.getFieldStatus());
        }

        List<String> problems = new ArrayList<>();
        for (String field : CRITICAL_FIELDS) {
            ExtractionFieldStatus status = statuses.get(field);
            boolean present = Boolean.TRUE.equals(values.get(field));
            if (!present) {
                problems.add(field + " is missing");
            } else if (status != null && status != ExtractionFieldStatus.EXTRACTED) {
                problems.add(field + " extraction is " + status);
            }
        }
        var evidence = CheckOutcome.evidenceOf("extractionStatus", ctx.extraction().getExtractionStatus().name(),
                "fieldStatuses", statuses.entrySet().stream().filter(e -> CRITICAL_FIELDS.contains(e.getKey()))
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().name(), (a, b) -> a,
                                java.util.LinkedHashMap::new)),
                "problems", problems);
        if (problems.isEmpty()) {
            return CheckOutcome.passed("CRITICAL_FIELDS", name, "All critical fields present and certain",
                    "All present", "All critical fields are present and not flagged uncertain.", evidence);
        }
        return CheckOutcome.failed("CRITICAL_FIELDS", name, ValidationSeverity.ERROR,
                "All critical fields present and certain", String.join("; ", problems),
                "Critical field problems: " + String.join("; ", problems) + ".", evidence);
    }
}
