package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LookupOptionRepository
        extends JpaRepository<ReferenceData.LookupOption, ReferenceData.OptionKey> {
    List<ReferenceData.LookupOption> findByActiveTrueOrderByListCodeAscSortOrderAsc();

    List<ReferenceData.LookupOption> findByListCodeAndActiveTrueOrderBySortOrderAsc(String listCode);

    boolean existsByListCodeAndCodeAndActiveTrue(String listCode, String code);
}
