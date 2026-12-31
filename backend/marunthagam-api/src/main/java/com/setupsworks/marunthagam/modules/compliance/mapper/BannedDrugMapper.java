package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugMatchResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.OfficialBannedRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface BannedDrugMapper {

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemName", source = "item.name")
    BannedDrugResponse toResponse(BannedDrug drug);

    BannedDrugSummaryResponse toSummary(BannedDrugRepository.Counts counts);

    BannedDrugMatchResponse toMatch(OfficialBannedRepository.Match match);
}
