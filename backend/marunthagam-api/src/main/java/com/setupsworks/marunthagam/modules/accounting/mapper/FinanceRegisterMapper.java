package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.domain.DepreciationSchedule;
import com.setupsworks.marunthagam.modules.accounting.domain.FixedAsset;
import com.setupsworks.marunthagam.modules.accounting.domain.Loan;
import com.setupsworks.marunthagam.modules.accounting.domain.LoanSchedule;
import com.setupsworks.marunthagam.modules.accounting.domain.TaxSection;
import com.setupsworks.marunthagam.modules.accounting.dto.response.FixedAssetResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LoanResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxDeductionResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxSectionResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.TaxDeductionRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface FinanceRegisterMapper {

    @Mapping(target = "cost", source = "asset.cost", qualifiedByName = "twoDecimals")
    @Mapping(target = "salvage", source = "asset.salvage", qualifiedByName = "twoDecimals")
    @Mapping(target = "ratePct", source = "asset.ratePct", qualifiedByName = "shortest")
    @Mapping(target = "bookValue", source = "bookValue", qualifiedByName = "twoDecimals")
    FixedAssetResponse toAsset(FixedAsset asset, BigDecimal bookValue, List<FixedAssetResponse.Year> schedule);

    @Mapping(target = "fyYear", source = "year.year")
    @Mapping(target = "opening", source = "year.opening", qualifiedByName = "twoDecimals")
    @Mapping(target = "depreciation", source = "year.charge", qualifiedByName = "twoDecimals")
    @Mapping(target = "closing", expression = "java(AmountText.two(year.closing()))")
    FixedAssetResponse.Year toYear(DepreciationSchedule.Year year, boolean booked);

    @Mapping(target = "principal", source = "loan.principal", qualifiedByName = "twoDecimals")
    @Mapping(target = "annualRatePct", source = "loan.annualRatePct", qualifiedByName = "shortest")
    @Mapping(target = "outstanding", source = "outstanding", qualifiedByName = "twoDecimals")
    LoanResponse toLoan(Loan loan, BigDecimal outstanding, List<LoanResponse.Instalment> schedule);

    @Mapping(target = "emi", expression = "java(AmountText.two(instalment.total()))")
    @Mapping(target = "principal", source = "instalment.principal", qualifiedByName = "twoDecimals")
    @Mapping(target = "interest", source = "instalment.interest", qualifiedByName = "twoDecimals")
    @Mapping(target = "balance", source = "instalment.balance", qualifiedByName = "twoDecimals")
    LoanResponse.Instalment toInstalment(LoanSchedule.Instalment instalment, boolean paid);

    @Mapping(target = "ratePct", qualifiedByName = "shortest")
    @Mapping(target = "threshold", qualifiedByName = "twoDecimals")
    TaxSectionResponse toSection(TaxSection section);

    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    @Mapping(target = "tax", qualifiedByName = "twoDecimals")
    TaxDeductionResponse toDeduction(TaxDeductionRepository.Row deduction);
}
