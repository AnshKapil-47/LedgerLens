package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoiceItemPoItemMatch;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceItemPoItemMatchRepository extends JpaRepository<InvoiceItemPoItemMatch, Long> {

    List<InvoiceItemPoItemMatch> findByInvoiceItemId(Long invoiceItemId);

    Optional<InvoiceItemPoItemMatch> findByInvoiceItemIdAndPurchaseOrderItemId(Long invoiceItemId, Long purchaseOrderItemId);

    List<InvoiceItemPoItemMatch> findByPurchaseOrderItemId(Long purchaseOrderItemId);

    /** Non-rejected allocations against one PO item from OTHER invoices that already carry the given decision. */
    @Query("select m from InvoiceItemPoItemMatch m where m.purchaseOrderItem.id = :poItemId "
            + "and m.invoiceItem.invoice.id <> :excludeInvoiceId and m.invoiceItem.invoice.decisionStatus = :decision "
            + "and m.matchStatus <> com.ledgerlens.enums.MatchStatus.REJECTED")
    List<InvoiceItemPoItemMatch> findPriorAllocations(@Param("poItemId") Long poItemId,
                                                      @Param("excludeInvoiceId") Long excludeInvoiceId,
                                                      @Param("decision") InvoiceDecisionStatus decision);

    /** Allocations of one invoice's lines (any PO), used for per-PO allocation of multi-PO invoices. */
    @Query("select m from InvoiceItemPoItemMatch m where m.invoiceItem.invoice.id = :invoiceId")
    List<InvoiceItemPoItemMatch> findByInvoiceId(@Param("invoiceId") Long invoiceId);
}
