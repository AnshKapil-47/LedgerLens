package com.ledgerlens.extraction;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.ledgerlens.ai.AiClientException;
import com.ledgerlens.document.ExtractedDocument;
import com.ledgerlens.document.ExtractedPage;
import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.enums.ExtractionMethod;
import com.ledgerlens.extraction.ParsedExtractionResult.ParsedField;
import com.ledgerlens.extraction.ParsedExtractionResult.ParsedLineItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class ExtractionResultValidator {

    private static final List<String> HEADER_FIELDS = List.of(
            "vendor_name",
            "invoice_number",
            "invoice_date",
            "due_date",
            "purchase_order_reference",
            "currency_code",
            "subtotal_amount",
            "tax_amount",
            "shipping_amount",
            "discount_amount",
            "total_amount"
    );

    private static final Set<String> DATE_FIELDS = Set.of("invoice_date", "due_date");
    private static final Set<String> MONETARY_FIELDS = Set.of(
            "subtotal_amount", "tax_amount", "shipping_amount", "discount_amount", "total_amount"
    );

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("MM/dd/yyyy"),
            DateTimeFormatter.ofPattern("M/d/yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH)
    );

    private final ObjectMapper objectMapper;

    public ExtractionResultValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedExtractionResult validateAndParse(String rawJson, ExtractedDocument document) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new AiClientException("AI_EMPTY_JSON", "AI returned empty extraction JSON", false);
        }

        String cleanedJson = stripMarkdownCodeFences(rawJson);
        JsonNode root;
        try {
            root = objectMapper.readTree(cleanedJson);
        } catch (Exception ex) {
            throw new AiClientException("AI_INVALID_JSON", "AI returned invalid JSON: " + ex.getMessage(), false, ex);
        }

        if (!root.isObject() || !root.has("fields") || !root.get("fields").isObject()) {
            throw new AiClientException("AI_INVALID_SCHEMA", "AI JSON is missing required 'fields' object", false);
        }

        BigDecimal overallConfidence = parseConfidence(root.get("overall_confidence"));
        JsonNode fieldsNode = root.get("fields");
        List<ParsedField> parsedFields = new ArrayList<>();

        for (String fieldName : HEADER_FIELDS) {
            JsonNode node = fieldsNode.get(fieldName);
            if (node == null || node.isNull()) {
                parsedFields.add(new ParsedField(fieldName, null, null, null,
                        ExtractionMethod.UNKNOWN, null, null, false, ExtractionFieldStatus.MISSING));
                continue;
            }

            String rawValue = textOrNull(node.get("raw_value"));
            Integer sourcePage = intOrNull(node.get("source_page"));
            String evidenceQuote = textOrNull(node.get("evidence_quote"));
            BigDecimal confidence = parseConfidence(node.get("confidence"));
            ExtractionMethod method = resolvePageMethod(document, sourcePage);
            boolean evidenceVerified = verifyEvidence(document, sourcePage, evidenceQuote);

            if (rawValue == null) {
                parsedFields.add(new ParsedField(fieldName, null, null, confidence,
                        method, sourcePage, evidenceQuote, evidenceVerified, ExtractionFieldStatus.MISSING));
                continue;
            }

            NormalizationOutcome norm = normalizeHeaderField(fieldName, rawValue);
            parsedFields.add(new ParsedField(
                    fieldName,
                    rawValue,
                    norm.normalizedValue(),
                    confidence,
                    method,
                    sourcePage,
                    evidenceQuote,
                    evidenceVerified,
                    norm.status()
            ));
        }

        List<ParsedLineItem> lineItems = parseLineItems(root.get("line_items"));
        Map<String, Object> structuredMap = objectMapper.convertValue(root, new TypeReference<>() {});
        return new ParsedExtractionResult(overallConfidence, structuredMap, parsedFields, lineItems);
    }

    private List<ParsedLineItem> parseLineItems(JsonNode itemsNode) {
        List<ParsedLineItem> items = new ArrayList<>();
        if (itemsNode == null || !itemsNode.isArray()) {
            return items;
        }
        int fallbackLine = 1;
        for (JsonNode itemNode : itemsNode) {
            if (!itemNode.isObject()) {
                continue;
            }
            Integer lineNum = intOrNull(itemNode.get("line_number"));
            int resolvedLine = (lineNum != null && lineNum > 0) ? lineNum : fallbackLine;
            fallbackLine = resolvedLine + 1;

            Map<String, Object> rawData = objectMapper.convertValue(itemNode, new TypeReference<>() {});
            items.add(new ParsedLineItem(
                    resolvedLine,
                    truncate(textOrNull(itemNode.get("description")), 500),
                    truncate(textOrNull(itemNode.get("item_code")), 64),
                    parseBigDecimal(textOrNull(itemNode.get("quantity")), 4, false),
                    truncate(textOrNull(itemNode.get("unit_of_measure")), 32),
                    parseBigDecimal(textOrNull(itemNode.get("unit_price")), 4, true),
                    parseBigDecimal(textOrNull(itemNode.get("tax_rate")), 4, true),
                    parseBigDecimal(textOrNull(itemNode.get("tax_amount")), 4, true),
                    parseBigDecimal(textOrNull(itemNode.get("line_subtotal")), 4, true),
                    parseBigDecimal(textOrNull(itemNode.get("line_total")), 4, true),
                    parseConfidence(itemNode.get("confidence")),
                    intOrNull(itemNode.get("source_page")),
                    textOrNull(itemNode.get("evidence_quote")),
                    rawData
            ));
        }
        return items;
    }

    private NormalizationOutcome normalizeHeaderField(String fieldName, String rawValue) {
        if (DATE_FIELDS.contains(fieldName)) {
            LocalDate parsed = parseDate(rawValue);
            return parsed != null
                    ? new NormalizationOutcome(parsed.toString(), ExtractionFieldStatus.EXTRACTED)
                    : new NormalizationOutcome(null, ExtractionFieldStatus.UNCERTAIN);
        }
        if (MONETARY_FIELDS.contains(fieldName)) {
            BigDecimal amount = parseBigDecimal(rawValue, 4, true);
            return amount != null
                    ? new NormalizationOutcome(amount.toPlainString(), ExtractionFieldStatus.EXTRACTED)
                    : new NormalizationOutcome(null, ExtractionFieldStatus.UNCERTAIN);
        }
        if ("currency_code".equals(fieldName)) {
            String upper = rawValue.trim().toUpperCase(Locale.ROOT);
            if (upper.matches("^[A-Z]{3}$")) {
                return new NormalizationOutcome(upper, ExtractionFieldStatus.EXTRACTED);
            }
            return new NormalizationOutcome(null, ExtractionFieldStatus.UNCERTAIN);
        }
        return new NormalizationOutcome(rawValue.trim(), ExtractionFieldStatus.EXTRACTED);
    }

    public LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {
                // Try next format
            }
        }
        return null;
    }

    public BigDecimal parseBigDecimal(String raw, int scale, boolean allowZero) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim()
                .replaceAll("[,\\s]", "")
                .replaceAll("^[$€£¥₹]", "");
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(cleaned).setScale(scale, RoundingMode.HALF_UP);
            if (value.compareTo(BigDecimal.ZERO) < 0) {
                return null;
            }
            if (!allowZero && value.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            return value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private BigDecimal parseConfidence(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        double val = node.asDouble();
        if (val < 0.0 || val > 1.0) {
            return null;
        }
        return BigDecimal.valueOf(val).setScale(4, RoundingMode.HALF_UP);
    }

    private ExtractionMethod resolvePageMethod(ExtractedDocument document, Integer sourcePage) {
        if (document == null || sourcePage == null) {
            return ExtractionMethod.AI_INTERPRETED;
        }
        return document.pages().stream()
                .filter(p -> p.pageNumber() == sourcePage)
                .map(ExtractedPage::extractionMethod)
                .findFirst()
                .orElse(ExtractionMethod.AI_INTERPRETED);
    }

    private boolean verifyEvidence(ExtractedDocument document, Integer sourcePage, String evidenceQuote) {
        if (document == null || evidenceQuote == null || evidenceQuote.isBlank()) {
            return false;
        }
        if (normalizeWhitespace(evidenceQuote).isEmpty()) {
            return false;
        }

        // A quote is verified only if it appears in text that did NOT come from the model: the PDF text layer, or
        // independent OCR text of an image-only page. A vision page with no OCR text has empty extractedText and can
        // therefore never be verified. An unknown source page never verifies.
        if (sourcePage != null) {
            return document.pages().stream()
                    .filter(p -> p.pageNumber() == sourcePage)
                    .anyMatch(p -> pageContainsQuote(p, evidenceQuote));
        }

        return document.pages().stream().anyMatch(p -> pageContainsQuote(p, evidenceQuote));
    }

    private boolean pageContainsQuote(ExtractedPage page, String quote) {
        if (page.extractedText() == null || page.extractedText().isBlank()) {
            return false;
        }
        // Digital text keeps the strict comparison; OCR-corroborated pages tolerate typical OCR/typographic noise.
        boolean lenient = page.extractionStatus() == ExtractedPage.PageExtractionStatus.IMAGE_ONLY;
        String q = lenient ? normalizeLenient(quote) : normalizeWhitespace(quote).toLowerCase(Locale.ROOT);
        String t = lenient ? normalizeLenient(page.extractedText()) : normalizeWhitespace(page.extractedText()).toLowerCase(Locale.ROOT);
        return !q.isEmpty() && t.contains(q);
    }

    /** Whitespace, case, typographic quotes/dashes and stray spaces around punctuation. Never changes digits or letters. */
    private String normalizeLenient(String input) {
        if (input == null) {
            return "";
        }
        String s = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFKC)
                .replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201C', '"').replace('\u201D', '"')
                .replaceAll("[\u2010\u2011\u2012\u2013\u2014\u2212]", "-")
                .replace('\u00A0', ' ');
        s = s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        return s.replaceAll("\\s*([,.:;/()\\-])\\s*", "$1");
    }

    private String normalizeWhitespace(String input) {
        return input == null ? "" : input.replaceAll("\\s+", " ").trim();
    }

    private String stripMarkdownCodeFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed;
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        return (text == null || text.isBlank()) ? null : text.trim();
    }

    private Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asInt();
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    private record NormalizationOutcome(String normalizedValue, ExtractionFieldStatus status) {
    }
}
