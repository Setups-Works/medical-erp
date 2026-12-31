package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.HsnReference;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Common pharmacy HSN codes, the same for every tenant. Read only. */
public interface HsnReferenceRepository extends Repository<HsnReference, String> {

    @Query("select h from HsnReference h order by h.place, h.code")
    List<HsnReference> findInOrder();
}
