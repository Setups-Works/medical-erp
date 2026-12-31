package com.setupsworks.marunthagam.modules.taxation.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.taxation.domain.RcmSupply;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmBranchResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmSupplyResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.RcmSupplyRepository.BranchOfCompany;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only. */
@Mapper(uses = TwoDecimals.class)
public interface RcmSupplyMapper {

    @Mapping(target = "id", source = "docId")
    @Mapping(target = "gstRate", qualifiedByName = "plain")
    RcmSupplyResponse toResponse(RcmSupply supply);

    RcmBranchResponse toBranch(BranchOfCompany branch);

    /** Without trailing zeros: "12", "7.5". */
    @Named("plain")
    default String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
