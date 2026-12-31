package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The financial years of a business's companies, for the year-end closing. It runs in the caller's transaction; the
 * caller checks permissions and the closing rules, and records the audit entry.
 */
public interface FinancialYears {

    /** Company by company in the order they were added, the latest year first. */
    List<Year> years(UUID tenantId);

    Optional<Year> year(UUID tenantId, UUID id);

    /** The same, held until the transaction ends. */
    Optional<Year> lock(UUID tenantId, UUID id);

    /** Adds the year that follows {@code latest}; its number series continue from that year's, counting from 1. */
    Started startAfter(UUID tenantId, Year latest, LocalDate end);

    void close(UUID tenantId, UUID id);

    void reopen(UUID tenantId, UUID id);

    record Year(UUID id, UUID companyId, String companyName, LocalDate start, LocalDate end, String status,
            long version) {

        public boolean isOpen() {
            return "OPEN".equals(status);
        }

        public boolean isClosed() {
            return "CLOSED".equals(status);
        }
    }

    /** {@code series}: how many number series were carried over. */
    record Started(UUID yearId, int series) {
    }
}
