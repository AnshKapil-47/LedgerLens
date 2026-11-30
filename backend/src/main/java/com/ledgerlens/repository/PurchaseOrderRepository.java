package com.ledgerlens.repository;

import com.ledgerlens.entity.PurchaseOrder;
import com.ledgerlens.enums.PurchaseOrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.QueryHint;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<PurchaseOrder> {

    List<PurchaseOrder> findByVendorId(Long vendorId);

    Optional<PurchaseOrder> findByVendorIdAndPoNumber(Long vendorId, String poNumber);

    List<PurchaseOrder> findByStatus(PurchaseOrderStatus status);

    /**
     * Takes {@code SELECT ... FOR UPDATE} row locks on the given purchase orders, in ascending id order (the
     * ORDER BY fixes the acquisition order so concurrent multi-PO validations cannot deadlock each other).
     * Must run inside a transaction; the locks are held until it commits or rolls back. A lock wait longer than
     * 10 seconds fails with a pessimistic-locking exception instead of hanging.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "10000"))
    @Query("select p from PurchaseOrder p where p.id in :ids order by p.id asc")
    List<PurchaseOrder> lockByIdsOrderedById(@Param("ids") Collection<Long> ids);
}
