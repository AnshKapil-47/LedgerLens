package com.ledgerlens.matching;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MatchingNormalizationUtils {

    private MatchingNormalizationUtils() {
    }

    public static String normalizeName(String input) {
        if (input == null) {
            return null;
        }
        String collapsed = input.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return collapsed.isEmpty() ? null : collapsed;
    }

    public static String normalizeCode(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = input.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * Single invoice-number normalization rule used by extraction, entity persistence and duplicate detection:
     * keep ASCII letters and digits only (drops whitespace, dashes, slashes) and upper-case the result.
     */
    public static String normalizeInvoiceNumber(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = input.replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT);
        return cleaned.isEmpty() ? null : cleaned;
    }

    public static List<String> splitPoReferences(String rawReference) {
        if (rawReference == null || rawReference.isBlank()) {
            return List.of();
        }
        String[] tokens = rawReference.split("[,;]+");
        Set<String> unique = new LinkedHashSet<>();
        for (String token : tokens) {
            String normalized = normalizeCode(token);
            if (normalized != null) {
                unique.add(normalized);
            }
        }
        return new ArrayList<>(unique);
    }
}
