package com.ledgerlens.masterdata;

import com.ledgerlens.dto.response.PageResponse;
import com.ledgerlens.entity.AuditEvent;
import com.ledgerlens.entity.Vendor;
import com.ledgerlens.enums.AuditActorType;
import com.ledgerlens.enums.VendorStatus;
import com.ledgerlens.exception.ApplicationException;
import com.ledgerlens.masterdata.MasterDataDtos.CreateVendorRequest;
import com.ledgerlens.masterdata.MasterDataDtos.VendorResponse;
import com.ledgerlens.repository.AuditEventRepository;
import com.ledgerlens.repository.VendorRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VendorService {

    private final VendorRepository vendorRepository;
    private final AuditEventRepository auditEventRepository;

    public VendorService(VendorRepository vendorRepository, AuditEventRepository auditEventRepository) {
        this.vendorRepository = vendorRepository;
        this.auditEventRepository = auditEventRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<VendorResponse> list(String q, VendorStatus status, int page, int size) {
        Specification<Vendor> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("legalName")), like),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("displayName"), "")), like),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("vendorCode"), "")), like)));
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        return PageResponse.of(vendorRepository
                .findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Order.asc("legalName"), Sort.Order.asc("id"))))
                .map(VendorService::toResponse));
    }

    @Transactional(readOnly = true)
    public VendorResponse get(Long id) {
        return toResponse(vendorRepository.findById(id).orElseThrow(
                () -> new ApplicationException("VENDOR_NOT_FOUND", "Vendor not found: " + id, HttpStatus.NOT_FOUND)));
    }

    @Transactional
    public VendorResponse create(CreateVendorRequest req) {
        String legalName = req.legalName().trim().replaceAll("\s+", " ");
        String code = blankToNull(req.vendorCode());
        if (vendorRepository.existsByLegalNameIgnoreCase(legalName)) {
            throw new ApplicationException("VENDOR_ALREADY_EXISTS",
                    "A vendor named '" + legalName + "' already exists", HttpStatus.CONFLICT);
        }
        if (code != null && vendorRepository.existsByVendorCodeIgnoreCase(code)) {
            throw new ApplicationException("VENDOR_CODE_EXISTS",
                    "Vendor code '" + code + "' is already in use", HttpStatus.CONFLICT);
        }
        Vendor vendor = new Vendor(code, legalName, req.status() != null ? req.status() : VendorStatus.ACTIVE);
        vendor.setDisplayName(blankToNull(req.displayName()));
        vendor.setEmail(blankToNull(req.email()));
        vendor.setPhone(blankToNull(req.phone()));
        vendor.setTaxIdentifier(blankToNull(req.taxIdentifier()));
        vendor.setCountryCode(req.countryCode() == null || req.countryCode().isBlank() ? null : req.countryCode().toUpperCase(Locale.ROOT));
        Vendor saved;
        try {
            saved = vendorRepository.saveAndFlush(vendor);
        } catch (DataIntegrityViolationException ex) {
            throw new ApplicationException("VENDOR_CODE_EXISTS", "Vendor code is already in use", HttpStatus.CONFLICT);
        }
        auditEventRepository.save(new AuditEvent("VENDOR_CREATED", "VENDOR", saved.getId(),
                AuditActorType.REVIEWER, "Public Demo Visitor",
                Map.of("legalName", saved.getLegalName(), "status", saved.getStatus().name())));
        return toResponse(saved);
    }

    static VendorResponse toResponse(Vendor v) {
        return new VendorResponse(v.getId(), v.getVendorCode(), v.getLegalName(), v.getDisplayName(), v.getEmail(),
                v.getPhone(), v.getTaxIdentifier(), v.getCountryCode(), v.getStatus().name(), v.getCreatedAt());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
