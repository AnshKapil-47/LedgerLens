package com.ledgerlens.repository;

import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.VendorStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorRepository extends JpaRepository<Vendor, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Vendor> {
    boolean existsByLegalNameIgnoreCase(String legalName);
    boolean existsByVendorCodeIgnoreCase(String vendorCode);

    Optional<Vendor> findByVendorCode(String vendorCode);

    List<Vendor> findByStatus(VendorStatus status);
}
