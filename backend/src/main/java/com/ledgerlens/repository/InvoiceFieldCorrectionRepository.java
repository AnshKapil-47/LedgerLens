package com.ledgerlens.repository;

import com.ledgerlens.entity.InvoiceFieldCorrection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceFieldCorrectionRepository extends JpaRepository<InvoiceFieldCorrection, Long> {

    List<InvoiceFieldCorrection> findByInvoiceIdOrderByCorrectedAtDescIdDesc(Long invoiceId);
}
