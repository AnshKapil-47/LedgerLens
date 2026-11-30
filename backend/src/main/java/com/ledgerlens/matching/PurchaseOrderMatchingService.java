package com.ledgerlens.matching;

import com.ledgerlens.dto.response.MatchingResponse;
import com.ledgerlens.dto.response.MatchingResponse.HeaderMatchDto;
import com.ledgerlens.dto.response.MatchingResponse.LineItemMatchDto;
import com.ledgerlens.dto.response.MatchingResponse.MatchedVendorDto;
import com.ledgerlens.dto.response.MatchingResponse.UnmatchedLineItemDto;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Invoice;
import com.ledgerlens.entity.InvoiceExtraction;
import com.ledgerlens.entity.InvoiceItem;
import com.ledgerlens.entity.InvoiceItemPoItemMatch;
import com.ledgerlens.entity.InvoicePoMatch;
import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.entity.PurchaseOrderItem;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.ExtractionStatus;
import com.ledgerlens.enums.MatchStatus;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.InvoiceExtractionRepository;
import com.ledgerlens.repository.InvoiceItemPoItemMatchRepository;
import com.ledgerlens.repository.InvoicePoMatchRepository;
import com.ledgerlens.repository.InvoiceRepository;
import com.ledgerlens.repository.PurchaseOrderRepository;
import com.ledgerlens.repository.VendorRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchaseOrderMatchingService {

    private static final BigDecimal SCORE_EXACT_PO = new BigDecimal("1.0000");
    private static final BigDecimal SCORE_EXACT_ITEM_CODE = new BigDecimal("1.0000");
    private static final BigDecimal SCORE_EXACT_DESCRIPTION = new BigDecimal("0.9000");

    private final InvoiceRepository invoiceRepository;
    private final InvoiceExtractionRepository extractionRepository;
    private final VendorRepository vendorRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final InvoicePoMatchRepository invoicePoMatchRepository;
    private final InvoiceItemPoItemMatchRepository itemMatchRepository;
    private final AuditEventRepository auditEventRepository;

    public PurchaseOrderMatchingService(
            InvoiceRepository invoiceRepository,
            InvoiceExtractionRepository extractionRepository,
            VendorRepository vendorRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            InvoicePoMatchRepository invoicePoMatchRepository,
            InvoiceItemPoItemMatchRepository itemMatchRepository,
            AuditEventRepository auditEventRepository
    ) {
        this.invoiceRepository = invoiceRepository;
        this.extractionRepository = extractionRepository;
        this.vendorRepository = vendorRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.invoicePoMatchRepository = invoicePoMatchRepository;
        this.itemMatchRepository = itemMatchRepository;
        this.auditEventRepository = auditEventRepository;
    }

    @Transactional
    public MatchingResponse executeMatching(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));

        InvoiceExtraction extraction = extractionRepository.findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(invoiceId)
                .orElseThrow(() -> new ApplicationException("EXTRACTION_REQUIRED",
                        "Invoice extraction must be completed before running PO matching", HttpStatus.CONFLICT));

        if (extraction.getExtractionStatus() == ExtractionStatus.FAILED
                || extraction.getExtractionStatus() == ExtractionStatus.PENDING
                || extraction.getExtractionStatus() == ExtractionStatus.IN_PROGRESS) {
            throw new ApplicationException("EXTRACTION_NOT_READY",
                    "Invoice extraction is in status " + extraction.getExtractionStatus() + "; cannot run matching",
                    HttpStatus.CONFLICT);
        }

        VendorResolution vendorResolution = resolveVendor(invoice);
        List<HeaderMatchOutcome> headerOutcomes = new ArrayList<>();
        String headerStatus;
        String headerExplanation;

        if (vendorResolution.vendor() == null) {
            headerStatus = "VENDOR_UNRESOLVED";
            headerExplanation = vendorResolution.explanation();
        } else {
            List<String> poRefs = MatchingNormalizationUtils.splitPoReferences(invoice.getPurchaseOrderReference());
            if (poRefs.isEmpty()) {
                headerStatus = "MISSING_REFERENCE";
                headerExplanation = "Purchase order reference is missing; header matching cannot be performed.";
            } else {
                List<PurchaseOrder> vendorPos = purchaseOrderRepository.findByVendorId(vendorResolution.vendor().getId());
                for (String poRef : poRefs) {
                    headerOutcomes.add(matchSinglePo(invoice, vendorResolution.vendor(), vendorPos, poRef));
                }
                invoicePoMatchRepository.flush();
                headerStatus = summarizeHeaderStatus(headerOutcomes);
                headerExplanation = summarizeHeaderExplanation(headerOutcomes);
            }
        }

        List<InvoicePoMatch> persistedHeaderMatches = invoicePoMatchRepository.findByInvoiceId(invoiceId);
        List<LineItemMatchDto> lineMatches = new ArrayList<>();
        List<UnmatchedLineItemDto> unmatchedItems = new ArrayList<>();

        List<PurchaseOrder> activeMatchedPos = persistedHeaderMatches.stream()
                .filter(m -> m.getMatchStatus() != MatchStatus.REJECTED)
                .map(InvoicePoMatch::getPurchaseOrder)
                .toList();

        matchLineItems(invoice, activeMatchedPos, lineMatches, unmatchedItems);

        auditEventRepository.save(new AuditEvent(
                "PO_MATCHING_EXECUTED",
                "INVOICE",
                invoice.getId(),
                AuditActorType.SYSTEM,
                "po-matching-engine",
                Map.of(
                        "vendorStatus", vendorResolution.status(),
                        "headerStatus", headerStatus,
                        "headerMatchCount", persistedHeaderMatches.size(),
                        "lineMatchCount", lineMatches.size(),
                        "unmatchedCount", unmatchedItems.size()
                )
        ));

        return buildResponse(invoice, vendorResolution.status(), vendorResolution.vendor(),
                headerStatus, headerExplanation, persistedHeaderMatches, lineMatches, unmatchedItems);
    }

    @Transactional(readOnly = true)
    public MatchingResponse getMatches(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ApplicationException("INVOICE_NOT_FOUND", "Invoice not found: " + invoiceId, HttpStatus.NOT_FOUND));

        Vendor vendor = invoice.getVendor();
        String vendorStatus = vendor != null ? "MATCHED" : "UNRESOLVED";
        List<InvoicePoMatch> headerMatches = invoicePoMatchRepository.findByInvoiceId(invoiceId);

        String headerStatus = headerMatches.isEmpty() ? "NO_MATCH" : "MATCHED";
        String headerExplanation = headerMatches.isEmpty()
                ? "No persisted purchase order matches found for this invoice."
                : headerMatches.size() + " persisted purchase order match(es) found.";

        List<LineItemMatchDto> lineMatchDtos = new ArrayList<>();
        List<UnmatchedLineItemDto> unmatched = new ArrayList<>();

        for (InvoiceItem item : invoice.getItems()) {
            List<InvoiceItemPoItemMatch> persistedLineMatches = itemMatchRepository.findByInvoiceItemId(item.getId());
            if (persistedLineMatches.isEmpty()) {
                unmatched.add(new UnmatchedLineItemDto(item.getId(), item.getLineNumber(), item.getItemCode(),
                        item.getDescription(), "No persisted line-item match."));
            } else {
                for (InvoiceItemPoItemMatch lm : persistedLineMatches) {
                    PurchaseOrderItem poItem = lm.getPurchaseOrderItem();
                    lineMatchDtos.add(new LineItemMatchDto(
                            lm.getId(),
                            item.getId(),
                            item.getLineNumber(),
                            poItem.getId(),
                            poItem.getLineNumber(),
                            poItem.getPurchaseOrder().getPoNumber(),
                            lm.getMatchStatus().name(),
                            "PERSISTED",
                            null,
                            lm.getMatchedQuantity(),
                            lm.getMatchedAmount(),
                            "Persisted line-item allocation."
                    ));
                }
            }
        }

        return buildResponse(invoice, vendorStatus, vendor, headerStatus, headerExplanation,
                headerMatches, lineMatchDtos, unmatched);
    }

    private VendorResolution resolveVendor(Invoice invoice) {
        if (invoice.getVendor() != null) {
            return new VendorResolution("ALREADY_ASSOCIATED", invoice.getVendor(),
                    "Invoice is already associated with vendor '" + invoice.getVendor().getLegalName() + "'.");
        }

        String normalizedExtracted = MatchingNormalizationUtils.normalizeName(invoice.getExtractedVendorName());
        if (normalizedExtracted == null) {
            return new VendorResolution("MISSING", null, "Extracted vendor name is missing; vendor cannot be identified.");
        }

        List<Vendor> candidates = new ArrayList<>();
        for (Vendor v : vendorRepository.findAll()) {
            String legal = MatchingNormalizationUtils.normalizeName(v.getLegalName());
            String display = MatchingNormalizationUtils.normalizeName(v.getDisplayName());
            if (normalizedExtracted.equals(legal) || normalizedExtracted.equals(display)) {
                candidates.add(v);
            }
        }

        if (candidates.isEmpty()) {
            return new VendorResolution("NO_MATCH", null,
                    "No existing vendor matched normalized name '" + normalizedExtracted + "'.");
        }
        if (candidates.size() > 1) {
            return new VendorResolution("AMBIGUOUS", null,
                    "Multiple vendors (" + candidates.size() + ") matched normalized name '" + normalizedExtracted + "'; manual selection required.");
        }

        Vendor matched = candidates.get(0);
        invoice.setVendor(matched);
        return new VendorResolution("MATCHED", matched,
                "Matched vendor '" + matched.getLegalName() + "' deterministically.");
    }

    private HeaderMatchOutcome matchSinglePo(Invoice invoice, Vendor vendor, List<PurchaseOrder> vendorPos, String normalizedRef) {
        List<PurchaseOrder> candidates = vendorPos.stream()
                .filter(po -> normalizedRef.equals(MatchingNormalizationUtils.normalizeCode(po.getPoNumber())))
                .toList();

        if (candidates.isEmpty()) {
            return new HeaderMatchOutcome("NO_MATCH",
                    "No purchase order found for vendor '" + vendor.getLegalName() + "' with PO number '" + normalizedRef + "'.");
        }
        if (candidates.size() > 1) {
            return new HeaderMatchOutcome("AMBIGUOUS",
                    "Multiple purchase orders matched PO number '" + normalizedRef + "'; ambiguous match skipped.");
        }

        PurchaseOrder po = candidates.get(0);
        BigDecimal matchedAmount = invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO;
        String explanation = "Matched vendor '" + vendor.getLegalName() + "' and exact PO number '" + po.getPoNumber() + "'.";

        Optional<InvoicePoMatch> existingOpt = invoicePoMatchRepository.findByInvoiceIdAndPurchaseOrderId(invoice.getId(), po.getId());
        if (existingOpt.isPresent()) {
            InvoicePoMatch existing = existingOpt.get();
            if (existing.getMatchStatus() == MatchStatus.CONFIRMED || existing.getMatchStatus() == MatchStatus.REJECTED) {
                return new HeaderMatchOutcome(existing.getMatchStatus().name(),
                        "Preserved existing " + existing.getMatchStatus() + " match for PO '" + po.getPoNumber() + "'.");
            }
            existing.setMatchingMethod("EXACT_VENDOR_PO_NUMBER");
            existing.setMatchScore(SCORE_EXACT_PO);
            existing.setMatchedAmount(matchedAmount);
            existing.setExplanation(explanation);
            return new HeaderMatchOutcome("MATCHED", explanation);
        }

        InvoicePoMatch match = new InvoicePoMatch(invoice, po, MatchStatus.SUGGESTED, "EXACT_VENDOR_PO_NUMBER", matchedAmount);
        match.setMatchScore(SCORE_EXACT_PO);
        match.setExplanation(explanation);
        invoicePoMatchRepository.save(match);
        return new HeaderMatchOutcome("MATCHED", explanation);
    }

    private void matchLineItems(
            Invoice invoice,
            List<PurchaseOrder> matchedPos,
            List<LineItemMatchDto> lineMatches,
            List<UnmatchedLineItemDto> unmatchedItems
    ) {
        if (matchedPos.isEmpty()) {
            for (InvoiceItem item : invoice.getItems()) {
                unmatchedItems.add(new UnmatchedLineItemDto(item.getId(), item.getLineNumber(), item.getItemCode(),
                        item.getDescription(), "No matched purchase order available for line-item matching."));
            }
            return;
        }

        for (InvoiceItem invItem : invoice.getItems()) {
            LineCandidateOutcome outcome = findUnambiguousPoItem(invItem, matchedPos);
            if (outcome.poItem() == null) {
                unmatchedItems.add(new UnmatchedLineItemDto(invItem.getId(), invItem.getLineNumber(),
                        invItem.getItemCode(), invItem.getDescription(), outcome.explanation()));
                continue;
            }

            PurchaseOrderItem poItem = outcome.poItem();
            BigDecimal qty = (invItem.getQuantity() != null && invItem.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                    ? invItem.getQuantity()
                    : poItem.getQuantity();
            BigDecimal amt = (invItem.getLineTotal() != null && invItem.getLineTotal().compareTo(BigDecimal.ZERO) >= 0)
                    ? invItem.getLineTotal()
                    : BigDecimal.ZERO;

            Optional<InvoiceItemPoItemMatch> existingOpt =
                    itemMatchRepository.findByInvoiceItemIdAndPurchaseOrderItemId(invItem.getId(), poItem.getId());

            InvoiceItemPoItemMatch saved;
            if (existingOpt.isPresent()) {
                InvoiceItemPoItemMatch existing = existingOpt.get();
                if (existing.getMatchStatus() == MatchStatus.CONFIRMED || existing.getMatchStatus() == MatchStatus.REJECTED) {
                    saved = existing;
                } else {
                    existing.setMatchedQuantity(qty);
                    existing.setMatchedAmount(amt);
                    saved = itemMatchRepository.save(existing);
                }
            } else {
                saved = itemMatchRepository.save(
                        new InvoiceItemPoItemMatch(invItem, poItem, qty, amt, MatchStatus.SUGGESTED));
            }

            lineMatches.add(new LineItemMatchDto(
                    saved.getId(),
                    invItem.getId(),
                    invItem.getLineNumber(),
                    poItem.getId(),
                    poItem.getLineNumber(),
                    poItem.getPurchaseOrder().getPoNumber(),
                    saved.getMatchStatus().name(),
                    outcome.method(),
                    outcome.score(),
                    saved.getMatchedQuantity(),
                    saved.getMatchedAmount(),
                    outcome.explanation()
            ));
        }
    }

    private LineCandidateOutcome findUnambiguousPoItem(InvoiceItem invItem, List<PurchaseOrder> matchedPos) {
        List<PurchaseOrderItem> allPoItems = matchedPos.stream()
                .flatMap(po -> po.getItems().stream())
                .toList();

        String normalizedItemCode = MatchingNormalizationUtils.normalizeCode(invItem.getItemCode());
        if (normalizedItemCode != null) {
            List<PurchaseOrderItem> codeMatches = allPoItems.stream()
                    .filter(pi -> normalizedItemCode.equals(MatchingNormalizationUtils.normalizeCode(pi.getItemCode())))
                    .toList();
            if (codeMatches.size() == 1) {
                return new LineCandidateOutcome(codeMatches.get(0), "EXACT_ITEM_CODE", SCORE_EXACT_ITEM_CODE,
                        "Matched by exact item_code '" + normalizedItemCode + "'.");
            }
            if (codeMatches.size() > 1) {
                return new LineCandidateOutcome(null, "AMBIGUOUS", null,
                        "Multiple PO line items (" + codeMatches.size() + ") matched item_code '" + normalizedItemCode + "'.");
            }
            return new LineCandidateOutcome(null, "NO_MATCH", null,
                    "No PO line item matched item_code '" + normalizedItemCode + "'.");
        }

        String normalizedDesc = MatchingNormalizationUtils.normalizeName(invItem.getDescription());
        if (normalizedDesc != null) {
            List<PurchaseOrderItem> descMatches = allPoItems.stream()
                    .filter(pi -> normalizedDesc.equals(MatchingNormalizationUtils.normalizeName(pi.getDescription())))
                    .toList();
            if (descMatches.size() == 1) {
                return new LineCandidateOutcome(descMatches.get(0), "EXACT_NORMALIZED_DESCRIPTION", SCORE_EXACT_DESCRIPTION,
                        "Matched by exact normalized description.");
            }
            if (descMatches.size() > 1) {
                return new LineCandidateOutcome(null, "AMBIGUOUS", null,
                        "Multiple PO line items (" + descMatches.size() + ") matched normalized description.");
            }
        }

        return new LineCandidateOutcome(null, "NO_MATCH", null,
                "No deterministic item_code or normalized description match found.");
    }

    private String summarizeHeaderStatus(List<HeaderMatchOutcome> outcomes) {
        if (outcomes.stream().anyMatch(o -> "AMBIGUOUS".equals(o.status()))) {
            return "AMBIGUOUS";
        }
        long matched = outcomes.stream().filter(o -> "MATCHED".equals(o.status()) || "CONFIRMED".equals(o.status())).count();
        if (matched == outcomes.size() && matched > 0) {
            return "MATCHED";
        }
        if (matched > 0) {
            return "PARTIAL_MATCH";
        }
        return "NO_MATCH";
    }

    private String summarizeHeaderExplanation(List<HeaderMatchOutcome> outcomes) {
        return outcomes.stream()
                .map(HeaderMatchOutcome::explanation)
                .reduce((a, b) -> a + " | " + b)
                .orElse("No purchase order references evaluated.");
    }

    private MatchingResponse buildResponse(
            Invoice invoice,
            String vendorStatus,
            Vendor vendor,
            String headerStatus,
            String headerExplanation,
            List<InvoicePoMatch> headerMatches,
            List<LineItemMatchDto> lineMatches,
            List<UnmatchedLineItemDto> unmatchedItems
    ) {
        MatchedVendorDto vendorDto = vendor != null
                ? new MatchedVendorDto(vendor.getId(), vendor.getVendorCode(), vendor.getLegalName(), vendor.getDisplayName())
                : null;

        // Deduplicate header DTOs by matchId
        Map<Long, HeaderMatchDto> headerDtos = new LinkedHashMap<>();
        for (InvoicePoMatch m : headerMatches) {
            headerDtos.put(m.getId(), new HeaderMatchDto(
                    m.getId(),
                    m.getPurchaseOrder().getId(),
                    m.getPurchaseOrder().getPoNumber(),
                    m.getMatchStatus().name(),
                    m.getMatchingMethod(),
                    m.getMatchScore(),
                    m.getMatchedAmount(),
                    m.getExplanation()
            ));
        }

        return new MatchingResponse(
                invoice.getId(),
                vendorStatus,
                vendorDto,
                invoice.getPurchaseOrderReference(),
                headerStatus,
                headerExplanation,
                new ArrayList<>(headerDtos.values()),
                lineMatches,
                unmatchedItems
        );
    }

    private record VendorResolution(String status, Vendor vendor, String explanation) {
    }

    private record HeaderMatchOutcome(String status, String explanation) {
    }

    private record LineCandidateOutcome(PurchaseOrderItem poItem, String method, BigDecimal score, String explanation) {
    }
}
