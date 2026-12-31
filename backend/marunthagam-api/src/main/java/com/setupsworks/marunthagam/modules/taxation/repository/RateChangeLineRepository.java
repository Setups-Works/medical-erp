package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeLine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The HSN codes of GST rate changes. */
public interface RateChangeLineRepository extends JpaRepository<RateChangeLine, UUID> {

    @Query("""
            select l from RateChangeLine l
             where l.tenantId = :tenantId and l.changeId = :changeId order by l.hsn""")
    List<RateChangeLine> findOfChange(@Param("tenantId") UUID tenantId, @Param("changeId") UUID changeId);
}
