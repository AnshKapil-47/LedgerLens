package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoiceExtractionItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceExtractionItemRepository extends JpaRepository<InvoiceExtractionItem, Long> {

    List<InvoiceExtractionItem> findByInvoiceExtractionIdOrderByLineNumberAsc(Long invoiceExtractionId);
}
