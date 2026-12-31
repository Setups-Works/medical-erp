package com.setupsworks.marunthagam.modules.accounting.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.JournalEntry;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    Optional<JournalEntry> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from JournalEntry j where j.tenantId = :tenantId and j.id = :id")
    Optional<JournalEntry> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Newest first.
     *
     * @param kind empty for every kind
     * @param status empty for every status
     * @param pattern a {@link SearchText} pattern over the number, narration and reference; {@code %} for all
     */
    @Query("""
            select j from JournalEntry j
             where j.tenantId = :tenantId and (:kind = '' or j.kind = :kind) and (:status = '' or j.status = :status)
               and (lower(j.docNo) like :pattern escape '!' or lower(j.narration) like :pattern escape '!'
                    or lower(j.reference) like :pattern escape '!')
               and j.date between :from and :to
             order by j.date desc, j.docNo desc""")
    Page<JournalEntry> search(@Param("tenantId") UUID tenantId, @Param("kind") String kind,
            @Param("status") String status, @Param("pattern") String pattern, @Param("from") LocalDate from,
            @Param("to") LocalDate to, Pageable page);
}
