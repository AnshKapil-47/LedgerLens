package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoiceExtractionField;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceExtractionFieldRepository extends JpaRepository<InvoiceExtractionField, Long> {

    List<InvoiceExtractionField> findByInvoiceExtractionIdOrderByIdAsc(Long invoiceExtractionId);
}
