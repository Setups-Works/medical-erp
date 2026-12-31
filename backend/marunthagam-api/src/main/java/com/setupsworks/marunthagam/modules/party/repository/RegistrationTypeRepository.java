package com.setupsworks.marunthagam.modules.party.repository;

import java.util.List;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.party.domain.RegistrationType;

import org.springframework.data.repository.Repository;

/** Read-only reference rows, the same for every tenant. */
public interface RegistrationTypeRepository extends Repository<RegistrationType, String> {

    List<RegistrationType> findByActiveTrueOrderBySortOrder();

    Optional<RegistrationType> findByCodeAndActiveTrue(String code);
}
