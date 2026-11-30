package com.ledgerlens.repository;

import com.ledgerlens.entity.ReviewAction;
import com.ledgerlens.enums.ReviewActionType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewActionRepository extends JpaRepository<ReviewAction, Long> {

    List<ReviewAction> findByInvoiceIdOrderByCreatedAtDesc(Long invoiceId);

    List<ReviewAction> findByInvoiceIdOrderByCreatedAtDescIdDesc(Long invoiceId);

    boolean existsByInvoiceIdAndActionTypeIn(Long invoiceId, Collection<ReviewActionType> actionTypes);

    Optional<ReviewAction> findFirstByInvoiceIdAndActionTypeOrderByCreatedAtDescIdDesc(Long invoiceId, ReviewActionType actionType);
}
