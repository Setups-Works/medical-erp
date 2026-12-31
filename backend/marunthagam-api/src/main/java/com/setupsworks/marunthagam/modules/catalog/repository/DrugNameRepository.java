package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.DrugName;

import org.springframework.data.repository.Repository;

/** The INN to US name map (CAT-21), the same for every tenant. Read only. */
public interface DrugNameRepository extends Repository<DrugName, String> {

    /** Only the salts whose US name differs. */
    List<DrugName> findByInnNameIn(Collection<String> salts);
}
