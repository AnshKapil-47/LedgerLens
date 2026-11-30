package com.ledgerlens.masterdata;

import com.ledgerlens.dto.response.PageResponse;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.entity.PurchaseOrderItem;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.PurchaseOrderStatus;
import com.ledgerlens.enums.VendorStatus;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.masterdata.MasterDataDtos.CreatePurchaseOrderItemRequest;
import com.ledgerlens.masterdata.MasterDataDtos.CreatePurchaseOrderRequest;
import com.ledgerlens.masterdata.MasterDataDtos.PurchaseOrderDetailResponse;
import com.ledgerlens.masterdata.MasterDataDtos.PurchaseOrderItemResponse;
import com.ledgerlens.masterdata.MasterDataDtos.PurchaseOrderSummaryResponse;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.PurchaseOrderItemRepository;
import com.ledgerlens.repository.PurchaseOrderRepository;
import com.ledgerlens.repository.VendorRepository;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase order management. POs created here are ordinary rows of the existing purchase_orders /
 * purchase_order_items tables, so the unchanged deterministic matching engine finds them by vendor + PO reference.
 * All money is computed on the server; the client-sent expectedTotal is only a cross-check.
 */
@Service
public class PurchaseOrderService {

    private static final BigDecimal TOTAL_TOLERANCE = new BigDecimal("0.01");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000000"); // 1e12, well inside NUMERIC(19,4)

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderItemRepository itemRepository;
    private final VendorRepository vendorRepository;
    private final AuditEventRepository auditEventRepository;

    public PurchaseOrderService(PurchaseOrderRepository purchaseOrderRepository, PurchaseOrderItemRepository itemRepository,
                                VendorRepository vendorRepository, AuditEventRepository auditEventRepository) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.itemRepository = itemRepository;
        this.vendorRepository = vendorRepository;
        this.auditEventRepository = auditEventRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderSummaryResponse> list(String q, Long vendorId, PurchaseOrderStatus status, int page, int size) {
        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            boolean countQuery = query.getResultType() == Long.class || query.getResultType() == long.class;
            var vendor = countQuery ? root.join("vendor", JoinType.LEFT) : (jakarta.persistence.criteria.Join<?, ?>) root.fetch("vendor", JoinType.LEFT);
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("poNumber")), like), cb.like(cb.lower(vendor.get("legalName")), like)));
            }
            if (vendorId != null) {
                p.add(cb.equal(vendor.get("id"), vendorId));
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<PurchaseOrder> result = purchaseOrderRepository.findAll(spec,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("poDate"), Sort.Order.desc("id"))));
        Map<Long, Integer> counts = new HashMap<>();
        if (!result.isEmpty()) {
            for (Object[] row : itemRepository.countByPurchaseOrderIds(result.getContent().stream().map(PurchaseOrder::getId).toList())) {
                counts.put((Long) row[0], ((Long) row[1]).intValue());
            }
        }
        return PageResponse.of(result.map(po -> new PurchaseOrderSummaryResponse(po.getId(), po.getPoNumber(),
                po.getVendor().getId(), vendorName(po.getVendor()), po.getPoDate(), po.getCurrencyCode(),
                po.getTotalAmount(), po.getStatus().name(), counts.getOrDefault(po.getId(), 0))));
    }

    @Transactional(readOnly = true)
    public PurchaseOrderDetailResponse get(Long id) {
        return toDetail(purchaseOrderRepository.findById(id).orElseThrow(
                () -> new ApplicationException("PURCHASE_ORDER_NOT_FOUND", "Purchase order not found: " + id, HttpStatus.NOT_FOUND)));
    }

    @Transactional
    public PurchaseOrderDetailResponse create(CreatePurchaseOrderRequest req) {
        Vendor vendor = vendorRepository.findById(req.vendorId()).orElseThrow(
                () -> new ApplicationException("VENDOR_NOT_FOUND", "Vendor not found: " + req.vendorId(), HttpStatus.NOT_FOUND));
        if (vendor.getStatus() == VendorStatus.BLOCKED) {
            throw new ApplicationException("VENDOR_BLOCKED", "Purchase orders cannot be created for a blocked vendor", HttpStatus.CONFLICT);
        }
        PurchaseOrderStatus status = req.status() != null ? req.status() : PurchaseOrderStatus.ISSUED;
        if (status != PurchaseOrderStatus.DRAFT && status != PurchaseOrderStatus.ISSUED) {
            throw invalid("A new purchase order can only be created as DRAFT or ISSUED");
        }
        if (req.expectedDeliveryDate() != null && req.expectedDeliveryDate().isBefore(req.poDate())) {
            throw invalid("Expected delivery date cannot be before the order date");
        }

        String poNumber = req.poNumber().trim();
        String normalized = MatchingNormalizationUtils.normalizeCode(poNumber);
        for (PurchaseOrder existing : purchaseOrderRepository.findByVendorId(vendor.getId())) {
            if (normalized != null && normalized.equals(MatchingNormalizationUtils.normalizeCode(existing.getPoNumber()))) {
                throw duplicate(poNumber, vendor);
            }
        }

        PurchaseOrder po = new PurchaseOrder(vendor, poNumber, req.poDate(), status, req.currencyCode().toUpperCase(Locale.ROOT));
        po.setExpectedDeliveryDate(req.expectedDeliveryDate());
        po.setNotes(req.notes() == null || req.notes().isBlank() ? null : req.notes().trim());

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        int line = 1;
        for (CreatePurchaseOrderItemRequest item : req.items()) {
            requireScale(item.quantity(), "Line " + line + " quantity");
            requireScale(item.unitPrice(), "Line " + line + " unit price");
            BigDecimal lineSubtotal = item.quantity().multiply(item.unitPrice()).setScale(4, RoundingMode.HALF_UP);
            BigDecimal rate = item.taxRate() == null ? BigDecimal.ZERO : item.taxRate().setScale(4, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(rate).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);
            if (lineTotal.compareTo(MAX_AMOUNT) > 0) {
                throw invalid("Line " + line + " amount is too large");
            }
            PurchaseOrderItem entity = new PurchaseOrderItem(line, item.description().trim(),
                    item.quantity().setScale(4, RoundingMode.HALF_UP), item.unitPrice().setScale(4, RoundingMode.HALF_UP));
            entity.setItemCode(item.itemCode() == null || item.itemCode().isBlank() ? null : item.itemCode().trim());
            entity.setUnitOfMeasure(item.unitOfMeasure() == null || item.unitOfMeasure().isBlank() ? null : item.unitOfMeasure().trim());
            entity.setTaxRate(rate);
            entity.setTaxAmount(lineTax);
            entity.setLineSubtotal(lineSubtotal);
            entity.setLineTotal(lineTotal);
            po.addItem(entity);
            subtotal = subtotal.add(lineSubtotal);
            tax = tax.add(lineTax);
            line++;
        }
        BigDecimal shipping = req.shippingAmount() == null ? BigDecimal.ZERO : req.shippingAmount().setScale(4, RoundingMode.HALF_UP);
        BigDecimal discount = req.discountAmount() == null ? BigDecimal.ZERO : req.discountAmount().setScale(4, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax).add(shipping).subtract(discount);
        if (total.signum() < 0) {
            throw invalid("Discount cannot exceed the order total");
        }
        if (total.compareTo(MAX_AMOUNT) > 0) {
            throw invalid("Order total is too large");
        }
        if (req.expectedTotal() != null && req.expectedTotal().subtract(total).abs().compareTo(TOTAL_TOLERANCE) > 0) {
            throw new ApplicationException("PO_TOTAL_MISMATCH",
                    "Expected total " + req.expectedTotal().setScale(2, RoundingMode.HALF_UP).toPlainString()
                            + " does not match the calculated total " + total.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                    HttpStatus.BAD_REQUEST);
        }
        po.setSubtotalAmount(subtotal);
        po.setTaxAmount(tax);
        po.setShippingAmount(shipping);
        po.setDiscountAmount(discount);
        po.setTotalAmount(total);

        PurchaseOrder saved;
        try {
            saved = purchaseOrderRepository.saveAndFlush(po);
        } catch (DataIntegrityViolationException ex) {
            throw duplicate(poNumber, vendor);
        }
        auditEventRepository.save(new AuditEvent("PURCHASE_ORDER_CREATED", "PURCHASE_ORDER", saved.getId(),
                AuditActorType.REVIEWER, "Public Demo Visitor",
                Map.of("poNumber", saved.getPoNumber(), "vendor", vendorName(vendor), "lineItems", req.items().size(),
                        "total", saved.getTotalAmount().setScale(2, RoundingMode.HALF_UP).toPlainString())));
        return toDetail(saved);
    }

    private static void requireScale(BigDecimal value, String label) {
        if (value.stripTrailingZeros().scale() > 4) {
            throw invalid(label + " may have at most 4 decimal places");
        }
        if (value.compareTo(MAX_AMOUNT) > 0) {
            throw invalid(label + " is too large");
        }
    }

    private static ApplicationException invalid(String message) {
        return new ApplicationException("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST);
    }

    private static ApplicationException duplicate(String poNumber, Vendor vendor) {
        return new ApplicationException("DUPLICATE_PO_NUMBER",
                "Purchase order '" + poNumber + "' already exists for vendor '" + vendorName(vendor) + "'", HttpStatus.CONFLICT);
    }

    private static String vendorName(Vendor v) {
        return v.getLegalName();
    }

    private static PurchaseOrderDetailResponse toDetail(PurchaseOrder po) {
        List<PurchaseOrderItemResponse> items = po.getItems().stream()
                .sorted(Comparator.comparing(PurchaseOrderItem::getLineNumber))
                .map(i -> new PurchaseOrderItemResponse(i.getId(), i.getLineNumber(), i.getItemCode(), i.getDescription(),
                        i.getQuantity(), i.getUnitOfMeasure(), i.getUnitPrice(), i.getTaxRate(), i.getTaxAmount(),
                        i.getLineSubtotal(), i.getLineTotal()))
                .toList();
        return new PurchaseOrderDetailResponse(po.getId(), po.getPoNumber(), po.getVendor().getId(), vendorName(po.getVendor()),
                po.getPoDate(), po.getExpectedDeliveryDate(), po.getCurrencyCode(), po.getStatus().name(),
                po.getSubtotalAmount(), po.getTaxAmount(), po.getShippingAmount(), po.getDiscountAmount(), po.getTotalAmount(),
                po.getNotes(), po.getCreatedAt(), items);
    }
}
