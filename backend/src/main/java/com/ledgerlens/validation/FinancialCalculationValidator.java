package com.ledgerlens.validation;

import com.ledgerlens.config.ValidationProperties;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.enums.ValidationSeverity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Arithmetic consistency of the invoice header and its lines. BigDecimal only; tolerances from configuration. */
@Service
public class FinancialCalculationValidator {

    private final ValidationProperties props;

    public FinancialCalculationValidator(ValidationProperties props) {
        this.props = props;
    }

    public List<CheckOutcome> validate(Invoice invoice) {
        return List.of(
                checkNegativeValues(invoice),
                checkInvoiceTotal(invoice),
                checkLineItemsComplete(invoice),
                checkLineSubtotalSum(invoice),
                checkQuantityTimesPrice(invoice),
                checkLineTotals(invoice));
    }

    private CheckOutcome checkNegativeValues(Invoice inv) {
        List<String> negatives = new ArrayList<>();
        addIfNegative(negatives, "subtotal", inv.getSubtotalAmount());
        addIfNegative(negatives, "tax", inv.getTaxAmount());
        addIfNegative(negatives, "shipping", inv.getShippingAmount());
        addIfNegative(negatives, "discount", inv.getDiscountAmount());
        addIfNegative(negatives, "total", inv.getTotalAmount());
        for (InvoiceItem i : inv.getItems()) {
            String p = "line " + i.getLineNumber() + " ";
            addIfNegative(negatives, p + "quantity", i.getQuantity());
            addIfNegative(negatives, p + "unitPrice", i.getUnitPrice());
            addIfNegative(negatives, p + "subtotal", i.getLineSubtotal());
            addIfNegative(negatives, p + "tax", i.getTaxAmount());
            addIfNegative(negatives, p + "total", i.getLineTotal());
        }
        String name = "No negative financial values";
        if (negatives.isEmpty()) {
            return CheckOutcome.passed("NEGATIVE_VALUES", name, "All amounts >= 0", "none negative",
                    "No negative financial values found.", CheckOutcome.evidenceOf());
        }
        return CheckOutcome.failed("NEGATIVE_VALUES", name, ValidationSeverity.ERROR, "All amounts >= 0",
                String.join(", ", negatives), "Negative financial values found (credit note or extraction error): "
                        + String.join(", ", negatives) + ".", CheckOutcome.evidenceOf("negativeFields", negatives));
    }

    private CheckOutcome checkInvoiceTotal(Invoice inv) {
        String name = "Invoice total = subtotal + tax + shipping - discount";
        List<String> missing = new ArrayList<>();
        if (inv.getSubtotalAmount() == null) missing.add("subtotal_amount");
        if (inv.getTaxAmount() == null) missing.add("tax_amount");
        if (inv.getTotalAmount() == null) missing.add("total_amount");
        if (!missing.isEmpty()) {
            return CheckOutcome.skipped("INVOICE_TOTAL", name, ValidationSeverity.ERROR,
                    "Required financial fields are missing and are not inferred: " + String.join(", ", missing) + ".",
                    CheckOutcome.evidenceOf("missingFields", missing));
        }
        // Shipping and discount are optional charges: an absent value means none was extracted and counts as 0.
        BigDecimal expected = MoneyUtils.round(inv.getSubtotalAmount().add(inv.getTaxAmount())
                .add(MoneyUtils.zeroIfNull(inv.getShippingAmount()))
                .subtract(MoneyUtils.zeroIfNull(inv.getDiscountAmount())), props.getMonetaryScale());
        BigDecimal actual = inv.getTotalAmount();
        BigDecimal diff = actual.subtract(expected);
        var evidence = CheckOutcome.evidenceOf("subtotal", MoneyUtils.str(inv.getSubtotalAmount()),
                "tax", MoneyUtils.str(inv.getTaxAmount()), "shipping", MoneyUtils.str(inv.getShippingAmount()),
                "discount", MoneyUtils.str(inv.getDiscountAmount()), "difference", MoneyUtils.str(diff),
                "tolerance", MoneyUtils.str(props.getAmountTolerance()));
        if (MoneyUtils.within(expected, actual, props.getAmountTolerance())) {
            return CheckOutcome.passed("INVOICE_TOTAL", name, MoneyUtils.str(expected), MoneyUtils.str(actual),
                    "Invoice total matches the computed total within tolerance.", evidence);
        }
        return CheckOutcome.failed("INVOICE_TOTAL", name, ValidationSeverity.ERROR, MoneyUtils.str(expected),
                MoneyUtils.str(actual), "Invoice total differs from the computed total by " + diff.toPlainString()
                        + " (tolerance " + props.getAmountTolerance().toPlainString() + ").", evidence);
    }

    /**
     * The per-line arithmetic checks below skip lines that lack figures, which would let an invoice with no (or
     * unreadable) line items pass silently. This check makes that gap visible and blocks automatic approval:
     * every invoice needs at least one line, and each line needs quantity, unit price and a line amount.
     */
    private CheckOutcome checkLineItemsComplete(Invoice inv) {
        String name = "Line items present and complete";
        if (inv.getItems().isEmpty()) {
            return CheckOutcome.failed("LINE_ITEMS_COMPLETE", name, ValidationSeverity.ERROR,
                    "At least one line item", "0 line items",
                    "No line items were extracted, so line-level amounts cannot be verified; manual review required.",
                    CheckOutcome.evidenceOf("lineCount", 0));
        }
        List<String> incomplete = new ArrayList<>();
        for (InvoiceItem i : inv.getItems()) {
            List<String> missing = new ArrayList<>();
            if (i.getQuantity() == null) missing.add("quantity");
            if (i.getUnitPrice() == null) missing.add("unit price");
            if (i.getLineSubtotal() == null && i.getLineTotal() == null) missing.add("line amount");
            if (!missing.isEmpty()) {
                incomplete.add("line " + i.getLineNumber() + " is missing " + String.join(", ", missing));
            }
        }
        var evidence = CheckOutcome.evidenceOf("lineCount", inv.getItems().size(), "incompleteLines", incomplete);
        if (incomplete.isEmpty()) {
            return CheckOutcome.passed("LINE_ITEMS_COMPLETE", name, "All lines complete",
                    inv.getItems().size() + " line(s) complete", "Every line has quantity, unit price and an amount.", evidence);
        }
        return CheckOutcome.failed("LINE_ITEMS_COMPLETE", name, ValidationSeverity.ERROR, "All lines complete",
                incomplete.size() + " of " + inv.getItems().size() + " line(s) incomplete",
                "Incomplete line items cannot be fully verified: " + String.join("; ", incomplete) + ".", evidence);
    }

    private CheckOutcome checkLineSubtotalSum(Invoice inv) {
        String name = "Invoice subtotal = sum of line subtotals";
        if (inv.getSubtotalAmount() == null || inv.getItems().isEmpty()
                || inv.getItems().stream().anyMatch(i -> i.getLineSubtotal() == null)) {
            return CheckOutcome.skipped("LINE_SUBTOTAL_SUM", name, ValidationSeverity.INFO,
                    "Not applicable: invoice subtotal or line subtotals are not all available.", CheckOutcome.evidenceOf());
        }
        BigDecimal sum = inv.getItems().stream().map(InvoiceItem::getLineSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        sum = MoneyUtils.round(sum, props.getMonetaryScale());
        var evidence = CheckOutcome.evidenceOf("lineCount", inv.getItems().size(),
                "tolerance", MoneyUtils.str(props.getAmountTolerance()));
        if (MoneyUtils.within(sum, inv.getSubtotalAmount(), props.getAmountTolerance())) {
            return CheckOutcome.passed("LINE_SUBTOTAL_SUM", name, MoneyUtils.str(sum), MoneyUtils.str(inv.getSubtotalAmount()),
                    "Line subtotals add up to the invoice subtotal.", evidence);
        }
        return CheckOutcome.failed("LINE_SUBTOTAL_SUM", name, ValidationSeverity.ERROR, MoneyUtils.str(sum),
                MoneyUtils.str(inv.getSubtotalAmount()), "Sum of line subtotals does not match the invoice subtotal.", evidence);
    }

    private CheckOutcome checkQuantityTimesPrice(Invoice inv) {
        String name = "Line quantity x unit price = line subtotal";
        List<String> mismatches = new ArrayList<>();
        int compared = 0;
        for (InvoiceItem i : inv.getItems()) {
            if (i.getQuantity() == null || i.getUnitPrice() == null || i.getLineSubtotal() == null) continue;
            compared++;
            BigDecimal expected = MoneyUtils.round(i.getQuantity().multiply(i.getUnitPrice()), props.getMonetaryScale());
            if (!MoneyUtils.within(expected, i.getLineSubtotal(), props.getAmountTolerance())) {
                mismatches.add("line " + i.getLineNumber() + ": expected " + expected.toPlainString()
                        + " but was " + i.getLineSubtotal().toPlainString());
            }
        }
        return lineResult("LINE_QTY_PRICE", name, compared, mismatches);
    }

    private CheckOutcome checkLineTotals(Invoice inv) {
        String name = "Line total = line subtotal + line tax";
        List<String> mismatches = new ArrayList<>();
        int compared = 0;
        for (InvoiceItem i : inv.getItems()) {
            if (i.getLineSubtotal() == null || i.getTaxAmount() == null || i.getLineTotal() == null) continue;
            compared++;
            BigDecimal expected = MoneyUtils.round(i.getLineSubtotal().add(i.getTaxAmount()), props.getMonetaryScale());
            if (!MoneyUtils.within(expected, i.getLineTotal(), props.getAmountTolerance())) {
                mismatches.add("line " + i.getLineNumber() + ": expected " + expected.toPlainString()
                        + " but was " + i.getLineTotal().toPlainString());
            }
        }
        return lineResult("LINE_ITEM_TOTAL", name, compared, mismatches);
    }

    private CheckOutcome lineResult(String code, String name, int compared, List<String> mismatches) {
        if (compared == 0) {
            return CheckOutcome.skipped(code, name, ValidationSeverity.INFO,
                    "Not applicable: no line has all the values needed for this check.", CheckOutcome.evidenceOf());
        }
        var evidence = CheckOutcome.evidenceOf("linesCompared", compared, "mismatches", mismatches,
                "tolerance", MoneyUtils.str(props.getAmountTolerance()));
        if (mismatches.isEmpty()) {
            return CheckOutcome.passed(code, name, "All lines consistent", compared + " line(s) consistent",
                    compared + " line(s) verified within tolerance.", evidence);
        }
        return CheckOutcome.failed(code, name, ValidationSeverity.ERROR, "All lines consistent",
                mismatches.size() + " of " + compared + " line(s) inconsistent",
                "Line calculation mismatch: " + String.join("; ", mismatches) + ".", evidence);
    }

    private static void addIfNegative(List<String> out, String label, BigDecimal v) {
        if (MoneyUtils.isNegative(v)) {
            out.add(label + "=" + v.toPlainString());
        }
    }
}
