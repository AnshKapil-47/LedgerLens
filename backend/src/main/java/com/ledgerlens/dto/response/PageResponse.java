package com.ledgerlens.dto.response;

import java.util.List;
import org.springframework.data.domain.Page;

/** Stable page envelope for list endpoints (the frontend relies on this shape). */
public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
