package com.ledgerlens.entity;

import com.ledgerlens.enums.ExtractionFieldStatus;
import com.ledgerlens.enums.ExtractionMethod;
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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "invoice_extraction_fields")
public class InvoiceExtractionField {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_extraction_id", nullable = false)
    private InvoiceExtraction invoiceExtraction;

    @Column(name = "field_name", nullable = false, length = 64)
    private String fieldName;

    @Column(name = "raw_value", columnDefinition = "TEXT")
    private String rawValue;

    @Column(name = "normalized_value", columnDefinition = "TEXT")
    private String normalizedValue;

    @Column(name = "confidence_score", precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_method", nullable = false, length = 32)
    private ExtractionMethod extractionMethod;

    @Column(name = "source_page")
    private Integer sourcePage;

    @Column(name = "evidence_quote", columnDefinition = "TEXT")
    private String evidenceQuote;

    @Column(name = "evidence_verified", nullable = false)
    private boolean evidenceVerified;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_status", nullable = false, length = 32)
    private ExtractionFieldStatus fieldStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InvoiceExtractionField() {
    }

    public InvoiceExtractionField(String fieldName, ExtractionMethod extractionMethod, ExtractionFieldStatus fieldStatus) {
        this.fieldName = fieldName;
        this.extractionMethod = extractionMethod;
        this.fieldStatus = fieldStatus;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public InvoiceExtraction getInvoiceExtraction() {
        return invoiceExtraction;
    }

    public void setInvoiceExtraction(InvoiceExtraction invoiceExtraction) {
        this.invoiceExtraction = invoiceExtraction;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getRawValue() {
        return rawValue;
    }

    public void setRawValue(String rawValue) {
        this.rawValue = rawValue;
    }

    public String getNormalizedValue() {
        return normalizedValue;
    }

    public void setNormalizedValue(String normalizedValue) {
        this.normalizedValue = normalizedValue;
    }

    public BigDecimal getConfidenceScore() {
        return confidenceScore;
    }

    public void setConfidenceScore(BigDecimal confidenceScore) {
        this.confidenceScore = confidenceScore;
    }

    public ExtractionMethod getExtractionMethod() {
        return extractionMethod;
    }

    public void setExtractionMethod(ExtractionMethod extractionMethod) {
        this.extractionMethod = extractionMethod;
    }

    public Integer getSourcePage() {
        return sourcePage;
    }

    public void setSourcePage(Integer sourcePage) {
        this.sourcePage = sourcePage;
    }

    public String getEvidenceQuote() {
        return evidenceQuote;
    }

    public void setEvidenceQuote(String evidenceQuote) {
        this.evidenceQuote = evidenceQuote;
    }

    public boolean isEvidenceVerified() {
        return evidenceVerified;
    }

    public void setEvidenceVerified(boolean evidenceVerified) {
        this.evidenceVerified = evidenceVerified;
    }

    public ExtractionFieldStatus getFieldStatus() {
        return fieldStatus;
    }

    public void setFieldStatus(ExtractionFieldStatus fieldStatus) {
        this.fieldStatus = fieldStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
