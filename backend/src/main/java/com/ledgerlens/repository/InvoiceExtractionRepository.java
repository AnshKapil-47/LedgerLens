package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoiceExtraction;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceExtractionRepository extends JpaRepository<InvoiceExtraction, Long> {

    Optional<InvoiceExtraction> findByProcessingRunId(Long processingRunId);

    Optional<InvoiceExtraction> findTopByProcessingRunInvoiceIdOrderByCreatedAtDesc(Long invoiceId);
}
