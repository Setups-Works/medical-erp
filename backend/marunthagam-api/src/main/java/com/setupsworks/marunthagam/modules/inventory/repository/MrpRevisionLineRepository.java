package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.MrpRevisionLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MrpRevisionLineRepository extends JpaRepository<MrpRevisionLine, UUID> {

}
