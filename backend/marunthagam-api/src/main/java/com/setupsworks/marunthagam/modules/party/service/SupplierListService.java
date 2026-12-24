package com.setupsworks.marunthagam.modules.party.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.repository.SupplierQueries;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Supplier list (/masters/suppliers, PTY-01): search by name, code, GSTIN or phone, active filter, server
 * paging. Read-only; needs {@code party.supplier.view}. Only SUPPLIER parties; customers and doctors never show.
 */
@Service
public class SupplierListService {

    public static final String VIEW = "party.supplier.view";
    static final int MIN_SEARCH = 2;

    private final SupplierQueries queries;
    private final PermissionChecker permissions;

    SupplierListService(SupplierQueries queries, PermissionChecker permissions) {
        this.queries = queries;
        this.permissions = permissions;
    }

    /** One supplier in the list. */
    public record SupplierSummary(UUID id, String code, String name, String printName, String gstin,
            String stateCode, String phone, Integer creditDays, boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record SupplierPage(List<SupplierSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public SupplierPage list(String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        SupplierQueries.Filter filter = new SupplierQueries.Filter(tenantId, search, active);
        long total = queries.count(filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<SupplierSummary> items = offset >= total ? List.of()
                : queries.page(filter, (int) offset, size).stream().map(SupplierListService::summary).toList();
        int totalPages = (int) ((total + size - 1) / size);
        return new SupplierPage(items, page, size, total, totalPages);
    }

    private static SupplierSummary summary(SupplierQueries.Row r) {
        return new SupplierSummary(r.id(), r.code(), r.name(), r.printName(), r.gstin(), r.stateCode(), r.phone(),
                r.creditDays(), r.active(), r.updatedAt(), r.version());
    }
}
