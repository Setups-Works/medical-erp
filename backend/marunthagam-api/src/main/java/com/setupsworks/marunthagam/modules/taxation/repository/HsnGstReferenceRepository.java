package com.setupsworks.marunthagam.modules.taxation.repository;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnGstReference;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** GST rates of pharmacy HSN codes, the same for every business. */
public interface HsnGstReferenceRepository extends Repository<HsnGstReference, HsnGstReference.Key> {

    /** The rows of every listed heading the code starts with, in force on the day: the longest heading and newest rate first. */
    @Query("""
            select r from HsnGstReference r
             where :hsn like concat(r.hsn, '%') and r.effectiveFrom <= :onDay
             order by length(r.hsn) desc, r.effectiveFrom desc, r.sortOrder""")
    List<HsnGstReference> findHeadings(@Param("hsn") String hsn, @Param("onDay") LocalDate onDay);

    /** Those of the longest heading, at its newest rates. */
    default List<HsnGstReference> closest(String hsn, LocalDate onDay) {
        List<HsnGstReference> found = findHeadings(hsn, onDay);
        return found.stream().filter(r -> r.getHsn().equals(found.getFirst().getHsn())
                && r.getEffectiveFrom().equals(found.getFirst().getEffectiveFrom())).toList();
    }
}
