package com.ledgerlens.repository;

import com.ledgerlens.entity.ValidationCheck;
import com.ledgerlens.enums.ValidationSeverity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationCheckRepository extends JpaRepository<ValidationCheck, Long> {

    List<ValidationCheck> findByProcessingRunId(Long processingRunId);

    List<ValidationCheck> findByProcessingRunIdAndSeverity(Long processingRunId, ValidationSeverity severity);
}
