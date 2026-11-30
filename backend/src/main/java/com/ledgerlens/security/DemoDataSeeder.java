package com.ledgerlens.security;

import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.entity.PurchaseOrderItem;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.PurchaseOrderStatus;
import com.ledgerlens.enums.VendorStatus;
import com.ledgerlens.repository.PurchaseOrderRepository;
import com.ledgerlens.repository.VendorRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently seeds minimal demonstration vendor and purchase orders when app.demo.seed-enabled=true.
 * Uses existing JPA entities and repositories; safe across restarts and redeployments.
 */
@Component
@ConditionalOnProperty(name = "app.demo.seed-enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    static final String DEMO_VENDOR_CODE = "DEMO-NORTHSTAR-001";

    private final VendorRepository vendorRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;

    public DemoDataSeeder(VendorRepository vendorRepository, PurchaseOrderRepository purchaseOrderRepository) {
        this.vendorRepository = vendorRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Vendor vendor = vendorRepository.findByVendorCode(DEMO_VENDOR_CODE).orElseGet(() -> {
            Vendor v = new Vendor(DEMO_VENDOR_CODE, "Northstar Office Supplies Ltd.", VendorStatus.ACTIVE);
            v.setDisplayName("Northstar Office Supplies");
            v.setEmail("billing@northstar-demo.example");
            v.setCountryCode("US");
            v.setCity("Seattle");
            v.setState("WA");
            return vendorRepository.save(v);
        });

        seedPurchaseOrderIfMissing(vendor, "PO-LL-2026-0081", LocalDate.now().minusDays(5));
        seedPurchaseOrderIfMissing(vendor, "PO-LL-2026-0082", LocalDate.now().minusDays(2));
        log.info("Demo seed check complete for vendor {}", DEMO_VENDOR_CODE);
    }

    private void seedPurchaseOrderIfMissing(Vendor vendor, String poNumber, LocalDate poDate) {
        if (purchaseOrderRepository.findByVendorIdAndPoNumber(vendor.getId(), poNumber).isPresent()) {
            return;
        }

        PurchaseOrder po = new PurchaseOrder(vendor, poNumber, poDate, PurchaseOrderStatus.ISSUED, "USD");
        po.setExpectedDeliveryDate(poDate.plusDays(14));
        po.setSubtotalAmount(new BigDecimal("550.0000"));
        po.setTaxAmount(new BigDecimal("44.0000"));
        po.setShippingAmount(BigDecimal.ZERO);
        po.setDiscountAmount(BigDecimal.ZERO);
        po.setTotalAmount(new BigDecimal("594.0000"));
        po.setNotes("Demonstration purchase order");

        PurchaseOrderItem kb = new PurchaseOrderItem(1, "Ergonomic Keyboard", new BigDecimal("10.0000"), new BigDecimal("45.0000"));
        kb.setItemCode("KB-ERG-01");
        kb.setUnitOfMeasure("EA");
        kb.setTaxRate(new BigDecimal("8.0000"));
        kb.setLineSubtotal(new BigDecimal("450.0000"));
        kb.setTaxAmount(new BigDecimal("36.0000"));
        kb.setLineTotal(new BigDecimal("486.0000"));
        po.addItem(kb);

        PurchaseOrderItem mouse = new PurchaseOrderItem(2, "Wireless Mouse", new BigDecimal("5.0000"), new BigDecimal("20.0000"));
        mouse.setItemCode("MS-WLS-02");
        mouse.setUnitOfMeasure("EA");
        mouse.setTaxRate(new BigDecimal("8.0000"));
        mouse.setLineSubtotal(new BigDecimal("100.0000"));
        mouse.setTaxAmount(new BigDecimal("8.0000"));
        mouse.setLineTotal(new BigDecimal("108.0000"));
        po.addItem(mouse);

        purchaseOrderRepository.save(po);
    }
}
