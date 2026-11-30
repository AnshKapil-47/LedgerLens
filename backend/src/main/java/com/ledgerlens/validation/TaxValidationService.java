package com.ledgerlens.validation;

import com.ledgerlens.config.ValidationProperties;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.enums.ValidationSeverity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Tax consistency. Never invents a rate: only compares values that were actually extracted. */
@Service
public class TaxValidationService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final ValidationProperties props;

    public TaxValidationService(ValidationProperties props) {
        this.props = props;
    }

    public CheckOutcome validate(Invoice inv) {
        String name = "Tax calculation";
        if (inv.getTaxAmount() == null) {
            return CheckOutcome.skipped("TAX_CALCULATION", name, ValidationSeverity.ERROR,
                    "Invoice tax amount is missing and is not inferred.", CheckOutcome.evidenceOf());
        }
        List<String> mismatches = new ArrayList<>();
        int compared = 0;

        boolean allLinesHaveTax = !inv.getItems().isEmpty() && inv.getItems().stream().allMatch(i -> i.getTaxAmount() != null);
        if (allLinesHaveTax) {
            compared++;
            BigDecimal lineTaxSum = MoneyUtils.round(inv.getItems().stream().map(InvoiceItem::getTaxAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add), props.getMonetaryScale());
            if (!MoneyUtils.within(lineTaxSum, inv.getTaxAmount(), props.getTaxTolerance())) {
                mismatches.add("invoice tax " + inv.getTaxAmount().toPlainString()
                        + " vs sum of line tax " + lineTaxSum.toPlainString());
            }
        }

        for (InvoiceItem i : inv.getItems()) {
            if (i.getTaxRate() == null || i.getLineSubtotal() == null || i.getTaxAmount() == null) continue;
            compared++;
            // tax_rate is stored as a percentage (0-100).
            BigDecimal expected = MoneyUtils.round(i.getLineSubtotal().multiply(i.getTaxRate()).divide(HUNDRED),
                    props.getMonetaryScale());
            if (!MoneyUtils.within(expected, i.getTaxAmount(), props.getTaxTolerance())) {
                mismatches.add("line " + i.getLineNumber() + ": " + i.getTaxRate().toPlainString() + "% of "
                        + i.getLineSubtotal().toPlainString() + " = " + expected.toPlainString()
                        + " but tax was " + i.getTaxAmount().toPlainString());
            }
        }

        if (compared == 0) {
            return CheckOutcome.skipped("TAX_CALCULATION", name, ValidationSeverity.INFO,
                    "No line-level tax data available; invoice tax is only covered by the invoice total check.",
                    CheckOutcome.evidenceOf());
        }
        var evidence = CheckOutcome.evidenceOf("comparisons", compared, "mismatches", mismatches,
                "tolerance", MoneyUtils.str(props.getTaxTolerance()));
        if (mismatches.isEmpty()) {
            return CheckOutcome.passed("TAX_CALCULATION", name, "Tax consistent", compared + " comparison(s) consistent",
                    "Invoice tax and line tax are consistent within tolerance.", evidence);
        }
        return CheckOutcome.failed("TAX_CALCULATION", name, ValidationSeverity.ERROR, "Tax consistent",
                mismatches.size() + " mismatch(es)", "Tax mismatch: " + String.join("; ", mismatches) + ".", evidence);
    }
}
