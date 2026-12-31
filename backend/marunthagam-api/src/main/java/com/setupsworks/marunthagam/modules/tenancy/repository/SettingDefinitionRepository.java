package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingDefinitionRepository extends JpaRepository<ReferenceData.SettingDefinition, String> {
    List<ReferenceData.SettingDefinition> findAllByOrderBySortOrderAsc();
}
