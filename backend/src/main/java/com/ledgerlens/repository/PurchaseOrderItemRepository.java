package com.ledgerlens.repository;

import com.ledgerlens.entity.PurchaseOrderItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderItemRepository extends JpaRepository<PurchaseOrderItem, Long> {

    List<PurchaseOrderItem> findByPurchaseOrderIdOrderByLineNumberAsc(Long purchaseOrderId);

    @org.springframework.data.jpa.repository.Query("select i.purchaseOrder.id, count(i) from PurchaseOrderItem i "
            + "where i.purchaseOrder.id in :ids group by i.purchaseOrder.id")
    List<Object[]> countByPurchaseOrderIds(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);
}
