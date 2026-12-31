package com.setupsworks.marunthagam.modules.party.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.CustomerGroupType;

import org.springframework.data.repository.Repository;

/** Read-only reference rows, the same for every tenant. */
public interface CustomerGroupTypeRepository extends Repository<CustomerGroupType, String> {

    List<CustomerGroupType> findAllByOrderBySortOrder();

    boolean existsByCode(String code);
}
