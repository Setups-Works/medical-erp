package com.setupsworks.marunthagam.modules.party.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.repository.CustomerQueries;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Customer list (/masters/customers, PTY-02 / PTY-03): retail customers and wholesale retailers together,
 * search by name, code, GSTIN or phone, type and active filters, server paging. Read-only; needs
 * {@code party.customer.view}. Suppliers and doctors never show.
 */
@Service
public class CustomerListService {

    public static final String VIEW = "party.customer.view";
    static final int MIN_SEARCH = 2;

    private final CustomerQueries queries;
    private final PermissionChecker permissions;

    CustomerListService(CustomerQueries queries, PermissionChecker permissions) {
        this.queries = queries;
        this.permissions = permissions;
    }

    /** One customer or retailer in the list; {@code type} is CUSTOMER or RETAILER. */
    public record CustomerSummary(UUID id, String type, String code, String name, String printName, String gstin,
            String stateCode, String phone, Integer creditDays, boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record CustomerPage(List<CustomerSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public CustomerPage list(String q, String type, Boolean active, int page, int size) {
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
        String kind = type == null || type.isBlank() ? null : type.trim().toUpperCase(java.util.Locale.ROOT);
        if (kind != null && !kind.equals("CUSTOMER") && !kind.equals("RETAILER")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_TYPE_INVALID",
                    "Choose customers or retailers.");
        }
        CustomerQueries.Filter filter = new CustomerQueries.Filter(tenantId, search, kind, active);
        long total = queries.count(filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<CustomerSummary> items = offset >= total ? List.of()
                : queries.page(filter, (int) offset, size).stream().map(CustomerListService::summary).toList();
        int totalPages = (int) ((total + size - 1) / size);
        return new CustomerPage(items, page, size, total, totalPages);
    }

    private static CustomerSummary summary(CustomerQueries.Row r) {
        return new CustomerSummary(r.id(), r.type(), r.code(), r.name(), r.printName(), r.gstin(), r.stateCode(),
                r.phone(), r.creditDays(), r.active(), r.updatedAt(), r.version());
    }
}
