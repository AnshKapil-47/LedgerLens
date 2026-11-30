package com.ledgerlens.repository;

import com.ledgerlens.entity.StoredDocument;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredDocumentRepository extends JpaRepository<StoredDocument, String> {
}
