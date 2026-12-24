package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RegistrationTypeRuleRepository extends JpaRepository<ReferenceData.RegistrationTypeRule, String> {
}
