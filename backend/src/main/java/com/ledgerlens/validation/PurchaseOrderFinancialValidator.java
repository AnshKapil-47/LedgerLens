package com.ledgerlens.validation;

import com.ledgerlens.config.ValidationProperties;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.entity.InvoiceItemPoItemMatch;
import com.ledgerlens.entity.InvoicePoMatch;
import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.entity.PurchaseOrderItem;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.MatchStatus;
import com.ledgerlens.enums.ValidationSeverity;
import com.ledgerlens.repository.InvoiceItemPoItemMatchRepository;
import com.ledgerlens.repository.InvoicePoMatchRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Cumulative PO limit validation. Only APPROVED invoices other than the current one consume a PO;
 * rejected, pending and review invoices never do. PO amounts and quantities are never modified.
 */
@Service
public class PurchaseOrderFinancialValidator {

    private final ValidationProperties props;
    private final InvoicePoMatchRepository poMatchRepository;
    private final InvoiceItemPoItemMatchRepository itemMatchRepository;

    public PurchaseOrderFinancialValidator(ValidationProperties props, InvoicePoMatchRepository poMatchRepository,
                                           InvoiceItemPoItemMatchRepository itemMatchRepository) {
        this.props = props;
        this.poMatchRepository = poMatchRepository;
        this.itemMatchRepository = itemMatchRepository;
    }

    public List<CheckOutcome> validate(ValidationContext ctx) {
        return List.of(checkRemainingAmount(ctx), checkRemainingQuantity(ctx));
    }

    private CheckOutcome checkRemainingAmount(ValidationContext ctx) {
        String name = "Invoice within remaining purchase order amount";
        Invoice invoice = ctx.invoice();
        List<InvoicePoMatch> matches = ctx.activeMatches();
        if (matches.isEmpty()) {
            return CheckOutcome.skipped("PO_REMAINING_AMOUNT", name, ValidationSeverity.ERROR,
                    "No matched purchase order to compare against.", CheckOutcome.evidenceOf());
        }
        if (invoice.getTotalAmount() == null) {
            return CheckOutcome.skipped("PO_REMAINING_AMOUNT", name, ValidationSeverity.ERROR,
                    "Invoice total is missing; PO balance cannot be evaluated.", CheckOutcome.evidenceOf());
        }

        Map<Long, BigDecimal> allocations = new LinkedHashMap<>();
        if (matches.size() == 1) {
            allocations.put(matches.get(0).getPurchaseOrder().getId(), invoice.getTotalAmount());
        } else {
            Optional<Map<Long, BigDecimal>> reliable = reliableLineAllocations(invoice);
            if (reliable.isEmpty()) {
                return CheckOutcome.skipped("PO_REMAINING_AMOUNT", name, ValidationSeverity.ERROR,
                        "Invoice references " + matches.size() + " purchase orders but its amount cannot be reliably "
                                + "split between them (every line needs a matched allocation); manual review required.",
                        CheckOutcome.evidenceOf("matchedPoCount", matches.size()));
            }
            allocations.putAll(reliable.get());
        }

        List<Map<String, Object>> perPo = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (InvoicePoMatch m : matches) {
            PurchaseOrder po = m.getPurchaseOrder();
            BigDecimal allocation = allocations.getOrDefault(po.getId(), BigDecimal.ZERO);
            BigDecimal consumed = consumedByApprovedInvoices(po, invoice.getId());
            BigDecimal remaining = po.getTotalAmount().subtract(consumed);
            boolean currencyMismatch = invoice.getCurrencyCode() != null && po.getCurrencyCode() != null
                    && !invoice.getCurrencyCode().equalsIgnoreCase(po.getCurrencyCode());
            boolean exceeds = allocation.compareTo(remaining.add(props.getPoAmountTolerance())) > 0;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("poNumber", po.getPoNumber());
            row.put("poTotal", MoneyUtils.str(po.getTotalAmount()));
            row.put("alreadyInvoicedApproved", MoneyUtils.str(consumed));
            row.put("remaining", MoneyUtils.str(remaining));
            row.put("currentAllocation", MoneyUtils.str(allocation));
            perPo.add(row);
            if (currencyMismatch) {
                problems.add("PO " + po.getPoNumber() + " currency " + po.getCurrencyCode() + " differs from invoice currency "
                        + invoice.getCurrencyCode());
            }
            if (exceeds) {
                problems.add("PO " + po.getPoNumber() + ": invoice allocation " + allocation.toPlainString()
                        + " exceeds remaining " + remaining.toPlainString());
            }
        }
        var evidence = CheckOutcome.evidenceOf("purchaseOrders", perPo, "tolerance", MoneyUtils.str(props.getPoAmountTolerance()));
        String expected = "Allocation <= remaining PO amount (+" + props.getPoAmountTolerance().toPlainString() + ")";
        String actual = perPo.toString();
        if (problems.isEmpty()) {
            return CheckOutcome.passed("PO_REMAINING_AMOUNT", name, expected, actual,
                    "Invoice allocation fits within the remaining amount of every matched purchase order.", evidence);
        }
        return CheckOutcome.failed("PO_REMAINING_AMOUNT", name, ValidationSeverity.ERROR, expected, actual,
                String.join("; ", problems) + ".", evidence);
    }

    private CheckOutcome checkRemainingQuantity(ValidationContext ctx) {
        String name = "Invoice quantities within remaining purchase order quantities";
        Invoice invoice = ctx.invoice();
        if (invoice.getItems().isEmpty()) {
            return CheckOutcome.skipped("PO_REMAINING_QUANTITY", name, ValidationSeverity.INFO,
                    "Invoice has no line items; quantity limits are not applicable.", CheckOutcome.evidenceOf());
        }
        if (ctx.activeMatches().isEmpty()) {
            return CheckOutcome.skipped("PO_REMAINING_QUANTITY", name, ValidationSeverity.ERROR,
                    "No matched purchase order to compare against.", CheckOutcome.evidenceOf());
        }

        List<String> problems = new ArrayList<>();
        Map<Long, BigDecimal> currentByPoItem = new LinkedHashMap<>();
        Map<Long, PurchaseOrderItem> poItems = new LinkedHashMap<>();
        for (InvoiceItem item : invoice.getItems()) {
            List<InvoiceItemPoItemMatch> lineMatches = itemMatchRepository.findByInvoiceItemId(item.getId()).stream()
                    .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED).toList();
            if (lineMatches.isEmpty()) {
                problems.add("line " + item.getLineNumber() + " has no matched PO line");
                continue;
            }
            for (InvoiceItemPoItemMatch lm : lineMatches) {
                if (lm.getMatchedQuantity() == null) {
                    problems.add("line " + item.getLineNumber() + " has no matched quantity");
                    continue;
                }
                PurchaseOrderItem poItem = lm.getPurchaseOrderItem();
                poItems.put(poItem.getId(), poItem);
                currentByPoItem.merge(poItem.getId(), lm.getMatchedQuantity(), BigDecimal::add);
            }
        }

        List<Map<String, Object>> perItem = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : currentByPoItem.entrySet()) {
            PurchaseOrderItem poItem = poItems.get(e.getKey());
            BigDecimal prior = itemMatchRepository
                    .findPriorAllocations(poItem.getId(), invoice.getId(), InvoiceDecisionStatus.APPROVED).stream()
                    .map(InvoiceItemPoItemMatch::getMatchedQuantity).filter(q -> q != null)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal remaining = poItem.getQuantity().subtract(prior);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("poNumber", poItem.getPurchaseOrder().getPoNumber());
            row.put("poLine", poItem.getLineNumber());
            row.put("poQuantity", MoneyUtils.str(poItem.getQuantity()));
            row.put("alreadyInvoicedApproved", MoneyUtils.str(prior));
            row.put("remaining", MoneyUtils.str(remaining));
            row.put("currentQuantity", MoneyUtils.str(e.getValue()));
            perItem.add(row);
            if (e.getValue().compareTo(remaining) > 0) {
                problems.add("PO " + poItem.getPurchaseOrder().getPoNumber() + " line " + poItem.getLineNumber()
                        + ": invoiced quantity " + e.getValue().toPlainString() + " exceeds remaining " + remaining.toPlainString());
            }
        }
        var evidence = CheckOutcome.evidenceOf("poLines", perItem, "problems", problems);
        if (problems.isEmpty()) {
            return CheckOutcome.passed("PO_REMAINING_QUANTITY", name, "Quantity <= remaining PO line quantity",
                    perItem.size() + " PO line(s) within limit", "Invoiced quantities fit within remaining PO line quantities.", evidence);
        }
        return CheckOutcome.failed("PO_REMAINING_QUANTITY", name, ValidationSeverity.ERROR,
                "Quantity <= remaining PO line quantity", problems.size() + " problem(s)",
                String.join("; ", problems) + ".", evidence);
    }

    /** Amount consumed on a PO by other APPROVED, non-rejected invoices. */
    private BigDecimal consumedByApprovedInvoices(PurchaseOrder po, Long currentInvoiceId) {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoicePoMatch prior : poMatchRepository.findPriorMatches(po.getId(), currentInvoiceId, InvoiceDecisionStatus.APPROVED)) {
            long activeForThatInvoice = poMatchRepository.findByInvoiceId(prior.getInvoice().getId()).stream()
                    .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED).count();
            if (activeForThatInvoice <= 1) {
                total = total.add(MoneyUtils.zeroIfNull(prior.getMatchedAmount()));
            } else {
                total = total.add(lineAllocationForPo(prior.getInvoice().getId(), po.getId()));
            }
        }
        return total;
    }

    private BigDecimal lineAllocationForPo(Long invoiceId, Long poId) {
        return itemMatchRepository.findByInvoiceId(invoiceId).stream()
                .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED)
                .filter(m -> m.getPurchaseOrderItem().getPurchaseOrder().getId().equals(poId))
                .map(m -> MoneyUtils.zeroIfNull(m.getMatchedAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Per-PO allocation from persisted line matches; empty when any line lacks a reliable allocation. */
    private Optional<Map<Long, BigDecimal>> reliableLineAllocations(Invoice invoice) {
        if (invoice.getItems().isEmpty()) {
            return Optional.empty();
        }
        Map<Long, BigDecimal> byPo = new LinkedHashMap<>();
        for (InvoiceItem item : invoice.getItems()) {
            List<InvoiceItemPoItemMatch> lineMatches = itemMatchRepository.findByInvoiceItemId(item.getId()).stream()
                    .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED).toList();
            if (item.getLineTotal() == null || lineMatches.size() != 1 || lineMatches.get(0).getMatchedAmount() == null) {
                return Optional.empty();
            }
            InvoiceItemPoItemMatch lm = lineMatches.get(0);
            byPo.merge(lm.getPurchaseOrderItem().getPurchaseOrder().getId(), lm.getMatchedAmount(), BigDecimal::add);
        }
        return Optional.of(byPo);
    }
}
