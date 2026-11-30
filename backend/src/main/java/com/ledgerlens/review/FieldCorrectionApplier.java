package com.ledgerlens.review;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import com.ledgerlens.repository.VendorRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The ONLY place where reviewer input touches invoice data. Fields are an explicit allowlist, each parsed to its
 * proper Java type; nothing is mapped generically from the request, and the AI extraction snapshot tables are never
 * written. Returns the original and the canonical corrected value as strings for the correction record.
 */
@Component
public class FieldCorrectionApplier {

    public static final Set<String> HEADER_FIELDS = Set.of(
            "vendorId", "invoiceNumber", "invoiceDate", "dueDate", "currencyCode", "purchaseOrderReference",
            "subtotalAmount", "taxAmount", "shippingAmount", "discountAmount", "totalAmount");
    public static final Set<String> LINE_FIELDS = Set.of(
            "description", "itemCode", "quantity", "unitPrice", "taxRate", "taxAmount", "lineSubtotal", "lineTotal");

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999999");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record Change(String original, String corrected) {
    }

    private final VendorRepository vendorRepository;

    public FieldCorrectionApplier(VendorRepository vendorRepository) {
        this.vendorRepository = vendorRepository;
    }

    public Change apply(Invoice invoice, InvoiceItem item, String field, String raw) {
        boolean line = item != null;
        if (line ? !LINE_FIELDS.contains(field) : !HEADER_FIELDS.contains(field)) {
            throw bad("FIELD_NOT_ALLOWED", "Field '" + field + "' cannot be corrected"
                    + (line ? " on a line item" : " on the invoice header"));
        }
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            throw bad("VALIDATION_ERROR", "A corrected value is required");
        }
        return line ? applyLine(item, field, value) : applyHeader(invoice, field, value);
    }

    private Change applyHeader(Invoice inv, String field, String value) {
        switch (field) {
            case "vendorId" -> {
                Long id = parseLong(field, value);
                Vendor vendor = vendorRepository.findById(id)
                        .orElseThrow(() -> bad("VENDOR_NOT_FOUND", "Vendor not found: " + id));
                String original = inv.getVendor() == null ? null : String.valueOf(inv.getVendor().getId());
                inv.setVendor(vendor);
                return change(original, String.valueOf(vendor.getId()));
            }
            case "invoiceNumber" -> {
                text(field, value, 128);
                String original = inv.getInvoiceNumber();
                inv.setInvoiceNumber(value);
                inv.setNormalizedInvoiceNumber(MatchingNormalizationUtils.normalizeInvoiceNumber(value));
                return change(original, value);
            }
            case "invoiceDate" -> {
                LocalDate d = parseDate(field, value);
                String original = str(inv.getInvoiceDate());
                inv.setInvoiceDate(d);
                return change(original, d.toString());
            }
            case "dueDate" -> {
                LocalDate d = parseDate(field, value);
                String original = str(inv.getDueDate());
                inv.setDueDate(d);
                return change(original, d.toString());
            }
            case "currencyCode" -> {
                if (!value.matches("^[A-Za-z]{3}$")) {
                    throw bad("VALIDATION_ERROR", "currencyCode must be a 3-letter ISO code");
                }
                String code = value.toUpperCase(Locale.ROOT);
                String original = inv.getCurrencyCode();
                inv.setCurrencyCode(code);
                return change(original, code);
            }
            case "purchaseOrderReference" -> {
                text(field, value, 128);
                String original = inv.getPurchaseOrderReference();
                inv.setPurchaseOrderReference(value);
                return change(original, value);
            }
            case "subtotalAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(inv.getSubtotalAmount());
                inv.setSubtotalAmount(v);
                return change(original, v.toPlainString());
            }
            case "taxAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(inv.getTaxAmount());
                inv.setTaxAmount(v);
                return change(original, v.toPlainString());
            }
            case "shippingAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(inv.getShippingAmount());
                inv.setShippingAmount(v);
                return change(original, v.toPlainString());
            }
            case "discountAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(inv.getDiscountAmount());
                inv.setDiscountAmount(v);
                return change(original, v.toPlainString());
            }
            case "totalAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(inv.getTotalAmount());
                inv.setTotalAmount(v);
                return change(original, v.toPlainString());
            }
            default -> throw bad("FIELD_NOT_ALLOWED", "Field '" + field + "' cannot be corrected");
        }
    }

    private Change applyLine(InvoiceItem item, String field, String value) {
        switch (field) {
            case "description" -> {
                text(field, value, 500);
                String original = item.getDescription();
                item.setDescription(value);
                return change(original, value);
            }
            case "itemCode" -> {
                text(field, value, 64);
                String original = item.getItemCode();
                item.setItemCode(value);
                return change(original, value);
            }
            case "quantity" -> {
                BigDecimal v = amount(field, value);
                String original = str(item.getQuantity());
                item.setQuantity(v);
                return change(original, v.toPlainString());
            }
            case "unitPrice" -> {
                BigDecimal v = amount(field, value);
                String original = str(item.getUnitPrice());
                item.setUnitPrice(v);
                return change(original, v.toPlainString());
            }
            case "taxRate" -> {
                BigDecimal v = amount(field, value);
                if (v.signum() < 0 || v.compareTo(HUNDRED) > 0) {
                    throw bad("VALIDATION_ERROR", "taxRate must be a percentage between 0 and 100");
                }
                String original = str(item.getTaxRate());
                item.setTaxRate(v);
                return change(original, v.toPlainString());
            }
            case "taxAmount" -> {
                BigDecimal v = amount(field, value);
                String original = str(item.getTaxAmount());
                item.setTaxAmount(v);
                return change(original, v.toPlainString());
            }
            case "lineSubtotal" -> {
                BigDecimal v = amount(field, value);
                String original = str(item.getLineSubtotal());
                item.setLineSubtotal(v);
                return change(original, v.toPlainString());
            }
            case "lineTotal" -> {
                BigDecimal v = amount(field, value);
                String original = str(item.getLineTotal());
                item.setLineTotal(v);
                return change(original, v.toPlainString());
            }
            default -> throw bad("FIELD_NOT_ALLOWED", "Field '" + field + "' cannot be corrected on a line item");
        }
    }

    private static Change change(String original, String corrected) {
        if (corrected.equals(original)) {
            throw bad("NO_CHANGE", "The corrected value equals the current value");
        }
        return new Change(original, corrected);
    }

    private static BigDecimal amount(String field, String value) {
        try {
            BigDecimal v = new BigDecimal(value);
            if (v.scale() > 4 || v.abs().compareTo(MAX_AMOUNT) > 0) {
                throw bad("VALIDATION_ERROR", field + " allows at most 4 decimal places and 15 integer digits");
            }
            return v.scale() < 0 ? v.setScale(0) : v;  // only expands exponent notation (1E+3); keeps 1080.00 as entered
        } catch (NumberFormatException ex) {
            throw bad("VALIDATION_ERROR", field + " must be a decimal number");
        }
    }

    private static LocalDate parseDate(String field, String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw bad("VALIDATION_ERROR", field + " must be an ISO date (yyyy-MM-dd)");
        }
    }

    private static Long parseLong(String field, String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw bad("VALIDATION_ERROR", field + " must be a numeric id");
        }
    }

    private static void text(String field, String value, int max) {
        if (value.length() > max) {
            throw bad("VALIDATION_ERROR", field + " must be at most " + max + " characters");
        }
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        return o instanceof BigDecimal b ? b.toPlainString() : o.toString();
    }

    private static ApplicationException bad(String code, String message) {
        return new ApplicationException(code, message, HttpStatus.BAD_REQUEST);
    }
}
