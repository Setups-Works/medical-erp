package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedgerGroup;

import org.springframework.data.repository.Repository;

/** The groups of the default chart: read only. */
public interface SystemLedgerGroupRepository extends Repository<SystemLedgerGroup, String> {

    List<SystemLedgerGroup> findAllByOrderBySortOrder();
}
