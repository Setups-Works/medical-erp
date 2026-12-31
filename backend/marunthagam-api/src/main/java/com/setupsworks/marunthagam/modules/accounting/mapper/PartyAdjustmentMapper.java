package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.api.PartyAdjustmentLedgerSource;
import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances;
import com.setupsworks.marunthagam.modules.accounting.domain.InterestSnapshot;
import com.setupsworks.marunthagam.modules.accounting.domain.PartyAdjustment;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ContraAvailableResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PartyAdjustmentResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentRepository.Names;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface PartyAdjustmentMapper {

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "amount", source = "document.amount", qualifiedByName = "twoDecimals")
    @Mapping(target = "interestPct", source = "document.interestPct", qualifiedByName = "shortest")
    PartyAdjustmentResponse toResponse(PartyAdjustment document, Names names,
            List<PartyAdjustmentResponse.Line> lines, List<String> notes);

    List<PartyAdjustmentResponse.Line> toLines(List<InterestSnapshot.Line> lines);

    @Mapping(target = "receivable", source = "limits.receivable", qualifiedByName = "twoDecimals")
    @Mapping(target = "payable", source = "limits.payable", qualifiedByName = "twoDecimals")
    @Mapping(target = "alreadySetOff", source = "alreadySetOff", qualifiedByName = "twoDecimals")
    @Mapping(target = "available", source = "available", qualifiedByName = "twoDecimals")
    ContraAvailableResponse toAvailable(PartyBalances.ContraLimits limits, LocalDate asOf, BigDecimal alreadySetOff,
            BigDecimal available);

    @Mapping(target = "openAmount", qualifiedByName = "twoDecimals")
    @Mapping(target = "interest", qualifiedByName = "twoDecimals")
    InterestSnapshot.Line toSnapshot(PartyBalances.InterestLine line);

    PartyAdjustmentLedgerSource.Posted toPosted(PartyAdjustment document, String branchName);
}
