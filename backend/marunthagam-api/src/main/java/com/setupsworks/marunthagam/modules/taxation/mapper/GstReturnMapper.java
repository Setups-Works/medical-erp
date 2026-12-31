package com.setupsworks.marunthagam.modules.taxation.mapper;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.ItemLines;
import com.setupsworks.marunthagam.modules.taxation.domain.Inward;
import com.setupsworks.marunthagam.modules.taxation.domain.Outward;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnBranchOptionResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnRepository.InwardLine;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnRepository.OutwardLine;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnSummaryRepository.BranchChoice;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnSummaryRepository.SoldLines;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** The report rows as the domain's own values. */
@Mapper
public interface GstReturnMapper {

    Outward toOutward(OutwardLine line);

    /** Credit is taken unless the purchase says not: a return whose purchase isn't known (null) counts too. */
    @Mapping(target = "inputCredit", expression = "java(!Boolean.FALSE.equals(line.getInputCredit()))")
    Inward toInward(InwardLine line);

    @Mapping(target = "gstRate", source = "rate")
    ItemLines toItemLines(SoldLines lines);

    HsnBranchOptionResponse toOption(BranchChoice branch);
}
