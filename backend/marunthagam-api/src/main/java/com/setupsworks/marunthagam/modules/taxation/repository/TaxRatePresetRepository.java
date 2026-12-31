package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.taxation.domain.TaxRatePreset;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Suggested GST rates, the same for every business. */
public interface TaxRatePresetRepository extends Repository<TaxRatePreset, String> {

    @Query("select p from TaxRatePreset p order by p.sortOrder, p.code")
    List<TaxRatePreset> findInOrder();
}
