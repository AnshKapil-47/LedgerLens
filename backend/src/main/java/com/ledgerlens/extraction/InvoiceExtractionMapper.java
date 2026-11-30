package com.ledgerlens.extraction;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtraction;
import com.ledgerlens.entity.InvoiceExtractionField;
import com.ledgerlens.entity.InvoiceExtractionItem;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import com.ledgerlens.extraction.ParsedExtractionResult.ParsedField;
import com.ledgerlens.extraction.ParsedExtractionResult.ParsedLineItem;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class InvoiceExtractionMapper {

    public void populateExtractionEntities(InvoiceExtraction extraction, ParsedExtractionResult parsed) {
        extraction.setOverallConfidence(parsed.overallConfidence());
        extraction.setStructuredExtraction(parsed.structuredJson());

        for (ParsedField pf : parsed.fields()) {
            InvoiceExtractionField field = new InvoiceExtractionField(
                    pf.fieldName(), pf.extractionMethod(), pf.fieldStatus());
            field.setRawValue(pf.rawValue());
            field.setNormalizedValue(pf.normalizedValue());
            field.setConfidenceScore(pf.confidenceScore());
            field.setSourcePage(pf.sourcePage());
            field.setEvidenceQuote(pf.evidenceQuote());
            field.setEvidenceVerified(pf.evidenceVerified());
            extraction.addField(field);
        }

        for (ParsedLineItem pli : parsed.lineItems()) {
            InvoiceExtractionItem item = new InvoiceExtractionItem(pli.lineNumber());
            item.setDescription(pli.description());
            item.setItemCode(pli.itemCode());
            item.setQuantity(pli.quantity());
            item.setUnitOfMeasure(pli.unitOfMeasure());
            item.setUnitPrice(pli.unitPrice());
            item.setTaxRate(pli.taxRate());
            item.setTaxAmount(pli.taxAmount());
            item.setLineSubtotal(pli.lineSubtotal());
            item.setLineTotal(pli.lineTotal());
            item.setConfidenceScore(pli.confidenceScore());
            item.setSourcePage(pli.sourcePage());
            item.setEvidenceQuote(pli.evidenceQuote());
            item.setRawData(pli.rawData());
            extraction.addItem(item);
        }
    }

    public void applyCandidateFieldsToInvoice(Invoice invoice, ParsedExtractionResult parsed) {
        Map<String, ParsedField> byName = parsed.fields().stream()
                .collect(Collectors.toMap(ParsedField::fieldName, Function.identity(), (a, b) -> a));

        setIfNull(invoice.getExtractedVendorName(), getNormalized(byName, "vendor_name"),
                v -> invoice.setExtractedVendorName(truncate(v, 255)));

        String invNum = getNormalized(byName, "invoice_number");
        if (invoice.getInvoiceNumber() == null && invNum != null) {
            invoice.setInvoiceNumber(truncate(invNum, 128));
            String normalized = MatchingNormalizationUtils.normalizeInvoiceNumber(invoice.getInvoiceNumber());
            invoice.setNormalizedInvoiceNumber(normalized == null ? null : truncate(normalized, 128));
        }

        if (invoice.getInvoiceDate() == null) {
            LocalDate d = parseLocalDate(getNormalized(byName, "invoice_date"));
            if (d != null) invoice.setInvoiceDate(d);
        }
        if (invoice.getDueDate() == null) {
            LocalDate d = parseLocalDate(getNormalized(byName, "due_date"));
            if (d != null) invoice.setDueDate(d);
        }

        setIfNull(invoice.getPurchaseOrderReference(), getNormalized(byName, "purchase_order_reference"),
                v -> invoice.setPurchaseOrderReference(truncate(v, 128)));
        setIfNull(invoice.getCurrencyCode(), getNormalized(byName, "currency_code"),
                invoice::setCurrencyCode);

        if (invoice.getSubtotalAmount() == null) invoice.setSubtotalAmount(parseDecimal(getNormalized(byName, "subtotal_amount")));
        if (invoice.getTaxAmount() == null) invoice.setTaxAmount(parseDecimal(getNormalized(byName, "tax_amount")));
        if (invoice.getShippingAmount() == null) invoice.setShippingAmount(parseDecimal(getNormalized(byName, "shipping_amount")));
        if (invoice.getDiscountAmount() == null) invoice.setDiscountAmount(parseDecimal(getNormalized(byName, "discount_amount")));
        if (invoice.getTotalAmount() == null) invoice.setTotalAmount(parseDecimal(getNormalized(byName, "total_amount")));

        if (invoice.getItems().isEmpty() && !parsed.lineItems().isEmpty()) {
            for (ParsedLineItem pli : parsed.lineItems()) {
                InvoiceItem item = new InvoiceItem(pli.lineNumber(), pli.description(), pli.quantity(), pli.unitPrice());
                item.setItemCode(pli.itemCode());
                item.setUnitOfMeasure(pli.unitOfMeasure());
                item.setTaxRate(pli.taxRate());
                item.setTaxAmount(pli.taxAmount());
                item.setLineSubtotal(pli.lineSubtotal());
                item.setLineTotal(pli.lineTotal());
                invoice.addItem(item);
            }
        }
    }

    private String getNormalized(Map<String, ParsedField> byName, String key) {
        ParsedField pf = byName.get(key);
        if (pf == null || pf.fieldStatus() != ExtractionFieldStatus.EXTRACTED) {
            return null;
        }
        return pf.normalizedValue();
    }

    private void setIfNull(String current, String candidate, java.util.function.Consumer<String> setter) {
        if (current == null && candidate != null && !candidate.isBlank()) {
            setter.accept(candidate);
        }
    }

    private LocalDate parseLocalDate(String s) {
        return s == null ? null : LocalDate.parse(s);
    }

    private BigDecimal parseDecimal(String s) {
        return s == null ? null : new BigDecimal(s);
    }

    private String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
