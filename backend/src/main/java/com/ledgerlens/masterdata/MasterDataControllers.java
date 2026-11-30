package com.ledgerlens.masterdata;

import com.ledgerlens.dto.response.PageResponse;
import com.ledgerlens.enums.PurchaseOrderStatus;
import com.ledgerlens.enums.VendorStatus;
import com.ledgerlens.masterdata.MasterDataDtos.CreatePurchaseOrderRequest;
import com.ledgerlens.masterdata.MasterDataDtos.CreateVendorRequest;
import com.ledgerlens.masterdata.MasterDataDtos.PurchaseOrderDetailResponse;
import com.ledgerlens.masterdata.MasterDataDtos.PurchaseOrderSummaryResponse;
import com.ledgerlens.masterdata.MasterDataDtos.VendorResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Vendor and purchase-order master data. Reads: any authenticated user. Creation: ADMIN (see SecurityConfig). */
public final class MasterDataControllers {

    private MasterDataControllers() {
    }

    static int clampSize(int size) {
        return Math.max(1, Math.min(size, 100));
    }

    @RestController
    @RequestMapping("/api/v1/vendors")
    public static class VendorController {
        private final VendorService vendorService;

        public VendorController(VendorService vendorService) {
            this.vendorService = vendorService;
        }

        @GetMapping
        public PageResponse<VendorResponse> list(@RequestParam(required = false) String q,
                                                 @RequestParam(required = false) VendorStatus status,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "25") int size) {
            return vendorService.list(q, status, Math.max(0, page), clampSize(size));
        }

        @GetMapping("/{id}")
        public VendorResponse get(@PathVariable Long id) {
            return vendorService.get(id);
        }

        @PostMapping
        @ResponseStatus(HttpStatus.CREATED)
        public VendorResponse create(@Valid @RequestBody CreateVendorRequest request) {
            return vendorService.create(request);
        }
    }

    @RestController
    @RequestMapping("/api/v1/purchase-orders")
    public static class PurchaseOrderController {
        private final PurchaseOrderService purchaseOrderService;

        public PurchaseOrderController(PurchaseOrderService purchaseOrderService) {
            this.purchaseOrderService = purchaseOrderService;
        }

        @GetMapping
        public PageResponse<PurchaseOrderSummaryResponse> list(@RequestParam(required = false) String q,
                                                               @RequestParam(required = false) Long vendorId,
                                                               @RequestParam(required = false) PurchaseOrderStatus status,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "25") int size) {
            return purchaseOrderService.list(q, vendorId, status, Math.max(0, page), clampSize(size));
        }

        @GetMapping("/{id}")
        public PurchaseOrderDetailResponse get(@PathVariable Long id) {
            return purchaseOrderService.get(id);
        }

        @PostMapping
        @ResponseStatus(HttpStatus.CREATED)
        public PurchaseOrderDetailResponse create(@Valid @RequestBody CreatePurchaseOrderRequest request) {
            return purchaseOrderService.create(request);
        }
    }
}
