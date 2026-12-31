package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxInstalment;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPayment;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPlan;
import com.setupsworks.marunthagam.modules.accounting.dto.response.IncomeTaxOverviewResponse;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface IncomeTaxMapper {

    @Mapping(target = "estimatedTax", source = "plan.estimatedTax", qualifiedByName = "twoDecimals")
    @Mapping(target = "taxDeducted", source = "plan.taxDeducted", qualifiedByName = "twoDecimals")
    @Mapping(target = "payable", source = "payable", qualifiedByName = "twoDecimals")
    IncomeTaxOverviewResponse.Estimate toEstimate(AdvanceTaxPlan plan, BigDecimal payable);

    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    IncomeTaxOverviewResponse.Payment toPayment(AdvanceTaxPayment payment);

    @Mapping(target = "percent", qualifiedByName = "shortest")
    @Mapping(target = "target", source = "target", qualifiedByName = "twoDecimals")
    @Mapping(target = "toPay", qualifiedByName = "twoDecimals")
    IncomeTaxOverviewResponse.Instalment toInstalment(AdvanceTaxSchedule.Line line);

    /** A date of the law when there is no estimate to work amounts out from. */
    @Mapping(target = "percent", source = "instalment.cumulativePercent", qualifiedByName = "shortest")
    @Mapping(target = "target", ignore = true)
    @Mapping(target = "toPay", ignore = true)
    @Mapping(target = "status", ignore = true)
    IncomeTaxOverviewResponse.Instalment toInstalment(AdvanceTaxInstalment instalment, LocalDate dueOn);
}
