package com.ledgerlens.entity;

import com.ledgerlens.enums.ReviewActionType;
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
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "review_actions")
public class ReviewAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "processing_run_id")
    private ProcessingRun processingRun;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 32)
    private ReviewActionType actionType;

    @Column(name = "reviewer_name", nullable = false, length = 255)
    private String reviewerName;

    @Column(name = "reviewer_reference", length = 128)
    private String reviewerReference;

    /** Acting application user (null for rows that predate authentication). */
    @Column(name = "reviewer_user_id")
    private Long reviewerUserId;

    @Column(name = "comments", columnDefinition = "TEXT")
    private String comments;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "action_details", columnDefinition = "jsonb")
    private Map<String, Object> actionDetails;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReviewAction() {
    }

    public ReviewAction(Invoice invoice, ReviewActionType actionType, String reviewerName) {
        this.invoice = invoice;
        this.actionType = actionType;
        this.reviewerName = reviewerName;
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

    public Invoice getInvoice() {
        return invoice;
    }

    public void setInvoice(Invoice invoice) {
        this.invoice = invoice;
    }

    public ProcessingRun getProcessingRun() {
        return processingRun;
    }

    public void setProcessingRun(ProcessingRun processingRun) {
        this.processingRun = processingRun;
    }

    public ReviewActionType getActionType() {
        return actionType;
    }

    public void setActionType(ReviewActionType actionType) {
        this.actionType = actionType;
    }

    public String getReviewerName() {
        return reviewerName;
    }

    public void setReviewerName(String reviewerName) {
        this.reviewerName = reviewerName;
    }

    public String getReviewerReference() {
        return reviewerReference;
    }

    public void setReviewerReference(String reviewerReference) {
        this.reviewerReference = reviewerReference;
    }

    public Long getReviewerUserId() {
        return reviewerUserId;
    }

    public void setReviewerUserId(Long reviewerUserId) {
        this.reviewerUserId = reviewerUserId;
    }

    public String getComments() {
        return comments;
    }

    public void setComments(String comments) {
        this.comments = comments;
    }

    public Map<String, Object> getActionDetails() {
        return actionDetails;
    }

    public void setActionDetails(Map<String, Object> actionDetails) {
        this.actionDetails = actionDetails;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
