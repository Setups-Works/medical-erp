package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.compliance.domain.AllergyFamily;

import org.springframework.data.repository.Repository;

public interface AllergyFamilyRepository extends Repository<AllergyFamily, AllergyFamily.Key> {

    List<AllergyFamily> findAll();
}
