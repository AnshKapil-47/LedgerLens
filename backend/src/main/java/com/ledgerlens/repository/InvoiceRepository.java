package com.ledgerlens.repository;

import com.ledgerlens.entity.Invoice;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.InvoiceProcessingStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

    /** Row lock used by review actions so approve/reject/correct on one invoice cannot interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "10000"))
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(@Param("id") Long id);

    long countByDecisionStatus(InvoiceDecisionStatus decisionStatus);

    List<Invoice> findByVendorId(Long vendorId);

    List<Invoice> findByProcessingStatus(InvoiceProcessingStatus processingStatus);

    List<Invoice> findByDecisionStatus(InvoiceDecisionStatus decisionStatus);

    List<Invoice> findByNormalizedInvoiceNumber(String normalizedInvoiceNumber);

    List<Invoice> findByFileSha256(String fileSha256);

    /** Earlier invoices (lower id) with the same file hash; the current invoice is never returned. */
    List<Invoice> findByFileSha256AndIdLessThan(String fileSha256, Long id);

    /**
     * Earlier invoices (lower id) of the same vendor with the same normalized invoice number. Legacy rows whose
     * normalized_invoice_number is NULL are matched by normalizing invoice_number in SQL with the same rule as
     * {@code MatchingNormalizationUtils.normalizeInvoiceNumber}; the stored rows are not modified.
     */
    /**
     * Earlier invoices (lower id) with the same file hash whose processing did NOT fail. A failed upload never
     * produced an invoice record worth duplicating (nothing was extracted), so re-uploading the same file after a
     * failure must not be flagged as a duplicate of the failed attempt.
     */
    @Query("select i from Invoice i where i.fileSha256 = :sha and i.id < :beforeId "
            + "and i.processingStatus <> com.ledgerlens.enums.InvoiceProcessingStatus.FAILED order by i.id")
    List<Invoice> findEarlierNonFailedByFileSha256(@Param("sha") String sha, @Param("beforeId") Long beforeId);

    @Query(value = "SELECT * FROM invoices WHERE vendor_id = :vendorId AND id < :beforeId "
            + "AND processing_status <> 'FAILED' AND ("
            + "normalized_invoice_number = :normalized OR (normalized_invoice_number IS NULL AND invoice_number IS NOT NULL "
            + "AND upper(regexp_replace(invoice_number, '[^a-zA-Z0-9]', '', 'g')) = :normalized)) ORDER BY id",
            nativeQuery = true)
    List<Invoice> findEarlierByVendorAndNormalizedNumber(@Param("vendorId") Long vendorId,
                                                         @Param("normalized") String normalized,
                                                         @Param("beforeId") Long beforeId);
}
