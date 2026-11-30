package com.ledgerlens.dashboard;

import java.util.Map;

/** Human explanations for validation check codes and processing error codes shown on the dashboard. */
final class ExceptionCatalog {

    private ExceptionCatalog() {
    }

    private static final Map<String, String> CHECKS = Map.ofEntries(
            Map.entry("DUPLICATE_FILE", "The same PDF file was already uploaded as an earlier invoice."),
            Map.entry("DUPLICATE_INVOICE_NUMBER", "Same vendor and invoice number as an earlier invoice (an exact repeat is a duplicate; a different amount or currency is a potential duplicate)."),
            Map.entry("VENDOR_STATUS", "The vendor could not be resolved, or is inactive, pending or blocked."),
            Map.entry("PO_MATCH", "No unambiguous purchase order match for this vendor and PO reference."),
            Map.entry("PO_STATUS", "The matched purchase order does not permit invoicing (cancelled, closed, draft or fully invoiced)."),
            Map.entry("CRITICAL_FIELDS", "A critical field (vendor, number, currency, subtotal, tax, total) is missing or was extracted with low certainty."),
            Map.entry("NEGATIVE_VALUES", "A negative amount or quantity was found (credit note or extraction error)."),
            Map.entry("INVOICE_TOTAL", "Invoice total differs from subtotal + tax + shipping - discount beyond the configured tolerance, or required amounts are missing."),
            Map.entry("LINE_ITEMS_COMPLETE", "No line items were extracted, or a line lacks quantity, unit price or amount."),
            Map.entry("LINE_SUBTOTAL_SUM", "The line subtotals do not add up to the invoice subtotal."),
            Map.entry("LINE_QTY_PRICE", "A line's quantity x unit price does not equal its subtotal."),
            Map.entry("LINE_ITEM_TOTAL", "A line total differs from its subtotal plus tax."),
            Map.entry("TAX_CALCULATION", "Invoice tax and line-level tax (or line rate x subtotal) are inconsistent, or tax is missing."),
            Map.entry("PO_REMAINING_AMOUNT", "The invoice exceeds the remaining amount of its purchase order, or the amount cannot be allocated reliably."),
            Map.entry("PO_REMAINING_QUANTITY", "Invoiced quantities exceed the remaining purchase order quantities, or lines have no PO line match."));

    private static final Map<String, String> PROCESSING = Map.ofEntries(
            Map.entry("OCR_UNAVAILABLE", "Tesseract OCR is not installed or not reachable on the server."),
            Map.entry("OCR_TIMEOUT", "OCR took longer than the configured timeout."),
            Map.entry("OCR_FAILED", "OCR could not read the document."),
            Map.entry("AI_UNAVAILABLE", "The AI extraction provider could not be reached."),
            Map.entry("AI_CREDENTIALS_MISSING", "No AI provider credentials are configured."),
            Map.entry("AI_TIMEOUT", "The AI extraction provider timed out."),
            Map.entry("AI_RATE_LIMITED", "The AI extraction provider rate-limited the request."),
            Map.entry("AI_INVALID_JSON", "The AI response was not valid JSON."),
            Map.entry("AI_INVALID_SCHEMA", "The AI response did not match the expected structure."),
            Map.entry("EMPTY_EXTRACTED_TEXT", "No text could be extracted from the document."),
            Map.entry("PDF_ENCRYPTED", "The PDF is encrypted."),
            Map.entry("PDF_TOO_COMPLEX", "The PDF holds more text than can be processed safely (memory guard)."),
            Map.entry("CORRUPT_PDF", "The PDF is corrupt or unreadable."),
            Map.entry("EXTRACTION_UNEXPECTED_ERROR", "An unexpected error occurred during extraction."));

    static String checkExplanation(String code) {
        return CHECKS.getOrDefault(code, "Validation check " + code + ".");
    }

    static String processingExplanation(String errorCode) {
        if (errorCode == null || errorCode.isBlank()) {
            return "The processing run failed without an error code.";
        }
        String known = PROCESSING.get(errorCode);
        if (known != null) {
            return known;
        }
        if (errorCode.startsWith("AI_")) {
            return "The AI extraction step failed (" + errorCode + ").";
        }
        if (errorCode.startsWith("OCR_")) {
            return "The OCR step failed (" + errorCode + ").";
        }
        return "Processing failed (" + errorCode + ").";
    }
}
