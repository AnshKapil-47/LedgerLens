package com.ledgerlens.entity;

import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.InvoiceProcessingStatus;
import com.ledgerlens.matching.MatchingNormalizationUtils;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "invoices")
public class Invoice extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_number", length = 128)
    private String invoiceNumber;

    @Column(name = "normalized_invoice_number", length = 128)
    private String normalizedInvoiceNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vendor_id")
    private Vendor vendor;

    @Column(name = "extracted_vendor_name", length = 255)
    private String extractedVendorName;

    @Column(name = "invoice_date")
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "purchase_order_reference", length = 128)
    private String purchaseOrderReference;

    @Column(name = "currency_code", length = 3)
    private String currencyCode;

    @Column(name = "subtotal_amount", precision = 19, scale = 4)
    private BigDecimal subtotalAmount;

    @Column(name = "tax_amount", precision = 19, scale = 4)
    private BigDecimal taxAmount;

    @Column(name = "shipping_amount", precision = 19, scale = 4)
    private BigDecimal shippingAmount;

    @Column(name = "discount_amount", precision = 19, scale = 4)
    private BigDecimal discountAmount;

    @Column(name = "total_amount", precision = 19, scale = 4)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 32)
    private InvoiceProcessingStatus processingStatus = InvoiceProcessingStatus.NOT_STARTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision_status", nullable = false, length = 32)
    private InvoiceDecisionStatus decisionStatus = InvoiceDecisionStatus.PENDING;

    @Column(name = "source_file_name", nullable = false, length = 255)
    private String sourceFileName;

    @Column(name = "storage_key", nullable = false, length = 512)
    private String storageKey;

    @Column(name = "file_content_type", nullable = false, length = 128)
    private String fileContentType;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<InvoiceItem> items = new ArrayList<>();

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    protected Invoice() {
    }

    public Invoice(String sourceFileName, String storageKey, String fileContentType, Long fileSizeBytes, String fileSha256) {
        this.sourceFileName = sourceFileName;
        this.storageKey = storageKey;
        this.fileContentType = fileContentType;
        this.fileSizeBytes = fileSizeBytes;
        this.fileSha256 = fileSha256;
    }

    /** Keeps normalized_invoice_number in sync whenever an invoice with a number is inserted or updated. */
    @PrePersist
    @PreUpdate
    void syncNormalizedInvoiceNumber() {
        if (invoiceNumber != null) {
            String normalized = MatchingNormalizationUtils.normalizeInvoiceNumber(invoiceNumber);
            if (normalized != null) {
                this.normalizedInvoiceNumber = normalized.length() > 128 ? normalized.substring(0, 128) : normalized;
            }
        }
    }

    public void addItem(InvoiceItem item) {
        items.add(item);
        item.setInvoice(this);
    }

    public Long getId() {
        return id;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public String getNormalizedInvoiceNumber() {
        return normalizedInvoiceNumber;
    }

    public void setNormalizedInvoiceNumber(String normalizedInvoiceNumber) {
        this.normalizedInvoiceNumber = normalizedInvoiceNumber;
    }

    public Vendor getVendor() {
        return vendor;
    }

    public void setVendor(Vendor vendor) {
        this.vendor = vendor;
    }

    public String getExtractedVendorName() {
        return extractedVendorName;
    }

    public void setExtractedVendorName(String extractedVendorName) {
        this.extractedVendorName = extractedVendorName;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public void setInvoiceDate(LocalDate invoiceDate) {
        this.invoiceDate = invoiceDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public String getPurchaseOrderReference() {
        return purchaseOrderReference;
    }

    public void setPurchaseOrderReference(String purchaseOrderReference) {
        this.purchaseOrderReference = purchaseOrderReference;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }

    public BigDecimal getSubtotalAmount() {
        return subtotalAmount;
    }

    public void setSubtotalAmount(BigDecimal subtotalAmount) {
        this.subtotalAmount = subtotalAmount;
    }

    public BigDecimal getTaxAmount() {
        return taxAmount;
    }

    public void setTaxAmount(BigDecimal taxAmount) {
        this.taxAmount = taxAmount;
    }

    public BigDecimal getShippingAmount() {
        return shippingAmount;
    }

    public void setShippingAmount(BigDecimal shippingAmount) {
        this.shippingAmount = shippingAmount;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public void setDiscountAmount(BigDecimal discountAmount) {
        this.discountAmount = discountAmount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public InvoiceProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(InvoiceProcessingStatus processingStatus) {
        this.processingStatus = processingStatus;
    }

    public InvoiceDecisionStatus getDecisionStatus() {
        return decisionStatus;
    }

    public void setDecisionStatus(InvoiceDecisionStatus decisionStatus) {
        this.decisionStatus = decisionStatus;
    }

    public String getSourceFileName() {
        return sourceFileName;
    }

    public void setSourceFileName(String sourceFileName) {
        this.sourceFileName = sourceFileName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getFileContentType() {
        return fileContentType;
    }

    public void setFileContentType(String fileContentType) {
        this.fileContentType = fileContentType;
    }

    public Long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public void setFileSizeBytes(Long fileSizeBytes) {
        this.fileSizeBytes = fileSizeBytes;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public void setFileSha256(String fileSha256) {
        this.fileSha256 = fileSha256;
    }

    public List<InvoiceItem> getItems() {
        return items;
    }

    public Long getVersion() {
        return version;
    }
}
