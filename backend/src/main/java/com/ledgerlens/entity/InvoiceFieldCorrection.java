package com.ledgerlens.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/** Append-only record of one reviewer correction (original vs corrected value). */
@Entity
@Immutable
@Table(name = "invoice_field_corrections")
public class InvoiceFieldCorrection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(name = "invoice_item_id")
    private Long invoiceItemId;

    @Column(name = "field_name", nullable = false, length = 64)
    private String fieldName;

    @Column(name = "original_value", columnDefinition = "TEXT")
    private String originalValue;

    @Column(name = "corrected_value", columnDefinition = "TEXT")
    private String correctedValue;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "corrected_by_user_id")
    private Long correctedByUserId;

    @Column(name = "review_action_id")
    private Long reviewActionId;

    @Column(name = "corrected_at", nullable = false, updatable = false)
    private Instant correctedAt;

    protected InvoiceFieldCorrection() {
    }

    public InvoiceFieldCorrection(Long invoiceId, Long invoiceItemId, String fieldName, String originalValue,
                                  String correctedValue, String reason, Long correctedByUserId, Long reviewActionId) {
        this.invoiceId = invoiceId;
        this.invoiceItemId = invoiceItemId;
        this.fieldName = fieldName;
        this.originalValue = originalValue;
        this.correctedValue = correctedValue;
        this.reason = reason;
        this.correctedByUserId = correctedByUserId;
        this.reviewActionId = reviewActionId;
    }

    @PrePersist
    void onCreate() {
        if (this.correctedAt == null) {
            this.correctedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public Long getInvoiceItemId() {
        return invoiceItemId;
    }

    public String getFieldName() {
        return fieldName;
    }

    public String getOriginalValue() {
        return originalValue;
    }

    public String getCorrectedValue() {
        return correctedValue;
    }

    public String getReason() {
        return reason;
    }

    public Long getCorrectedByUserId() {
        return correctedByUserId;
    }

    public Long getReviewActionId() {
        return reviewActionId;
    }

    public Instant getCorrectedAt() {
        return correctedAt;
    }
}
