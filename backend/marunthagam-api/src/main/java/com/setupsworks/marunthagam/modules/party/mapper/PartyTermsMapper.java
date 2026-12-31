package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.domain.DiscountDefaults;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTermsResponse;

import org.mapstruct.Mapper;

@Mapper
public interface PartyTermsMapper {

    /** {@code credit}: the terms that apply, null for a supplier, whose credit fields then all stay empty. */
    default PartyTermsResponse toResponse(Party party, CreditRules.Effective credit) {
        CustomerGroup group = party.getGroup();
        DiscountDefaults own = party.discounts();
        return new PartyTermsResponse(party.getId(), group == null ? null : group.getId().toString(),
                group == null ? null : group.getName(), TwoDecimals.text(party.getOpeningBalance()),
                party.getOpeningSide(), party.getVersion(), TwoDecimals.text(own.discountPct()),
                TwoDecimals.text(own.cashDiscountPct()), TwoDecimals.text(own.specialDiscountPct()),
                TwoDecimals.text(own.maxDiscountPct()),
                group == null ? null : TwoDecimals.text(group.getDiscountPct()),
                group == null ? null : TwoDecimals.text(group.getMaxDiscountPct()),
                credit == null ? null : TwoDecimals.text(party.getCreditLimit()),
                credit == null ? null : party.getCreditDays(),
                credit == null ? null : TwoDecimals.text(credit.limit()), credit == null ? null : credit.days(),
                credit == null ? null : credit.source().name());
    }
}
