package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoicePoMatch;
import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.enums.MatchStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoicePoMatchRepository extends JpaRepository<InvoicePoMatch, Long> {

    List<InvoicePoMatch> findByInvoiceId(Long invoiceId);

    Optional<InvoicePoMatch> findByInvoiceIdAndPurchaseOrderId(Long invoiceId, Long purchaseOrderId);

    List<InvoicePoMatch> findByPurchaseOrderId(Long purchaseOrderId);

    List<InvoicePoMatch> findByMatchStatus(MatchStatus matchStatus);

    /** Non-rejected header matches to a PO from OTHER invoices that already carry the given decision. */
    @Query("select m from InvoicePoMatch m where m.purchaseOrder.id = :poId and m.invoice.id <> :excludeInvoiceId "
            + "and m.invoice.decisionStatus = :decision and m.matchStatus <> com.ledgerlens.enums.MatchStatus.REJECTED")
    List<InvoicePoMatch> findPriorMatches(@Param("poId") Long poId,
                                          @Param("excludeInvoiceId") Long excludeInvoiceId,
                                          @Param("decision") InvoiceDecisionStatus decision);
}
