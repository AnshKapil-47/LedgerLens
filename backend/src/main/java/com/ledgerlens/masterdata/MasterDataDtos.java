package com.ledgerlens.masterdata;

import com.ledgerlens.enums.PurchaseOrderStatus;
import com.ledgerlens.enums.VendorStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class MasterDataDtos {

    private MasterDataDtos() {
    }

    public record CreateVendorRequest(
            @NotBlank @Size(max = 255) String legalName,
            @Size(max = 64) String vendorCode,
            @Size(max = 255) String displayName,
            @Email @Size(max = 255) String email,
            @Size(max = 50) String phone,
            @Size(max = 64) String taxIdentifier,
            @Pattern(regexp = "^[A-Za-z]{2}$", message = "must be a 2-letter ISO country code") String countryCode,
            VendorStatus status
    ) {
    }

    public record VendorResponse(
            Long id,
            String vendorCode,
            String legalName,
            String displayName,
            String email,
            String phone,
            String taxIdentifier,
            String countryCode,
            String status,
            Instant createdAt
    ) {
    }

    public record CreatePurchaseOrderItemRequest(
            @NotBlank @Size(max = 500) String description,
            @Size(max = 64) String itemCode,
            @NotNull @DecimalMin(value = "0", inclusive = false, message = "must be greater than 0") BigDecimal quantity,
            @Size(max = 32) String unitOfMeasure,
            @NotNull @DecimalMin(value = "0", message = "must not be negative") BigDecimal unitPrice,
            @DecimalMin(value = "0", message = "must not be negative") @DecimalMax(value = "100", message = "must be at most 100") BigDecimal taxRate
    ) {
    }

    public record CreatePurchaseOrderRequest(
            @NotNull Long vendorId,
            @NotBlank @Size(max = 64) String poNumber,
            @NotNull LocalDate poDate,
            LocalDate expectedDeliveryDate,
            @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "must be a 3-letter ISO currency code") String currencyCode,
            PurchaseOrderStatus status,
            @DecimalMin(value = "0", message = "must not be negative") BigDecimal shippingAmount,
            @DecimalMin(value = "0", message = "must not be negative") BigDecimal discountAmount,
            /** Optional client-side total; when present it must equal the server-computed total. */
            @DecimalMin(value = "0", message = "must not be negative") BigDecimal expectedTotal,
            @Size(max = 2000) String notes,
            @NotEmpty @Size(max = 200) List<@Valid CreatePurchaseOrderItemRequest> items
    ) {
    }

    public record PurchaseOrderItemResponse(
            Long id,
            Integer lineNumber,
            String itemCode,
            String description,
            BigDecimal quantity,
            String unitOfMeasure,
            BigDecimal unitPrice,
            BigDecimal taxRate,
            BigDecimal taxAmount,
            BigDecimal lineSubtotal,
            BigDecimal lineTotal
    ) {
    }

    public record PurchaseOrderSummaryResponse(
            Long id,
            String poNumber,
            Long vendorId,
            String vendorName,
            LocalDate poDate,
            String currencyCode,
            BigDecimal totalAmount,
            String status,
            int itemCount
    ) {
    }

    public record PurchaseOrderDetailResponse(
            Long id,
            String poNumber,
            Long vendorId,
            String vendorName,
            LocalDate poDate,
            LocalDate expectedDeliveryDate,
            String currencyCode,
            String status,
            BigDecimal subtotalAmount,
            BigDecimal taxAmount,
            BigDecimal shippingAmount,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            String notes,
            Instant createdAt,
            List<PurchaseOrderItemResponse> items
    ) {
    }
}
