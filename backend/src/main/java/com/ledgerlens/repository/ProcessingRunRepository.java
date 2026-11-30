package com.ledgerlens.repository;

import com.ledgerlens.entity.ProcessingRun;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingRunRepository extends JpaRepository<ProcessingRun, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<ProcessingRun> {

    List<ProcessingRun> findByInvoiceIdOrderByRunNumberDesc(Long invoiceId);

    Optional<ProcessingRun> findFirstByInvoiceIdOrderByRunNumberDesc(Long invoiceId);

    Optional<ProcessingRun> findByInvoiceIdAndRunNumber(Long invoiceId, Integer runNumber);
}
