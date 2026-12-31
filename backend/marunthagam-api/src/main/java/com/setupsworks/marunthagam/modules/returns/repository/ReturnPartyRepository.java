package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;

import org.springframework.data.repository.Repository;

/** A link to the supplier or customer; the party facade has already said that it exists. */
public interface ReturnPartyRepository extends Repository<ReturnParty, UUID> {

    ReturnParty getReferenceById(UUID id);
}
