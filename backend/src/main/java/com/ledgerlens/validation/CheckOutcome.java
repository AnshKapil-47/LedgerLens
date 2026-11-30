package com.ledgerlens.validation;

import com.ledgerlens.enums.ValidationResult;
import com.ledgerlens.enums.ValidationSeverity;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Result of one deterministic validation rule, before persistence.
 * Severity semantics: CRITICAL+FAILED = hard rejection, ERROR = blocks approval (review),
 * WARNING/INFO = advisory.
 */
public record CheckOutcome(
        String code,
        String name,
        ValidationResult result,
        ValidationSeverity severity,
        String expected,
        String actual,
        String message,
        Map<String, Object> evidence
) {

    public static CheckOutcome passed(String code, String name, String expected, String actual, String message,
                                      Map<String, Object> evidence) {
        return new CheckOutcome(code, name, ValidationResult.PASSED, ValidationSeverity.INFO, expected, actual, message, evidence);
    }

    public static CheckOutcome failed(String code, String name, ValidationSeverity severity, String expected,
                                      String actual, String message, Map<String, Object> evidence) {
        return new CheckOutcome(code, name, ValidationResult.FAILED, severity, expected, actual, message, evidence);
    }

    /** Rule could not run. ERROR severity means the missing data is critical and blocks approval. */
    public static CheckOutcome skipped(String code, String name, ValidationSeverity severity, String message,
                                       Map<String, Object> evidence) {
        return new CheckOutcome(code, name, ValidationResult.SKIPPED, severity, null, null, message, evidence);
    }

    public boolean isHardFailure() {
        return result == ValidationResult.FAILED && severity == ValidationSeverity.CRITICAL;
    }

    public boolean blocksApproval() {
        return result == ValidationResult.FAILED
                || (result == ValidationResult.SKIPPED
                && (severity == ValidationSeverity.ERROR || severity == ValidationSeverity.CRITICAL));
    }

    public static Map<String, Object> evidenceOf(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
