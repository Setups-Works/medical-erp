package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedger;

import org.springframework.data.repository.Repository;

/** The ledgers every business gets: read only. */
public interface SystemLedgerRepository extends Repository<SystemLedger, String> {

    Optional<SystemLedger> findByCode(String code);

    List<SystemLedger> findAllByOrderBySortOrderAscNameAsc();

    /** Those of the default chart; the others are made when a posting first needs them. */
    List<SystemLedger> findByGroupCodeIsNotNullOrderBySortOrder();
}
