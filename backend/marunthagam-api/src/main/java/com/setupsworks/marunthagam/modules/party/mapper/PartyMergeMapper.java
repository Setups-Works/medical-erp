package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyMergeRules;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergeCandidatePageResponse.Candidate;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergePreviewResponse.Field;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergePreviewResponse.Side;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergeResponse.Survivor;

import org.mapstruct.Mapper;

/** {@code city} is the one of the party's billing address, or null. */
@Mapper
public interface PartyMergeMapper {

    Candidate toCandidate(Party party, String city);

    Side toSide(Party party, String city);

    Survivor toSurvivor(Party party);

    /** The rows of the side-by-side table. */
    default List<Field> toFields(Party keep, String keepCity, Party merge, String mergeCity) {
        return List.of(field("code", "Code", keep.getCode(), merge.getCode()),
                field("name", "Name", keep.getName(), merge.getName()),
                field("printName", "Print name", keep.getPrintName(), merge.getPrintName()),
                field("gstin", "GSTIN", keep.getGstin(), merge.getGstin()),
                field("stateCode", "State code", keep.getStateCode(), merge.getStateCode()),
                field("phone", "Phone", keep.getPhone(), merge.getPhone()),
                field("city", "City", keepCity, mergeCity),
                field("registrationType", "Registration type", keep.getRegistrationType(), merge.getRegistrationType()),
                field("partyKind", "Party kind", keep.getKind(), merge.getKind()),
                field("creditDays", "Credit days", number(keep.getCreditDays()), number(merge.getCreditDays())),
                field("creditLimit", "Credit limit", TwoDecimals.text(keep.getCreditLimit()),
                        TwoDecimals.text(merge.getCreditLimit())),
                field("group", "Customer group", group(keep), group(merge)),
                field("discountPct", "Default discount %", TwoDecimals.text(keep.discounts().discountPct()),
                        TwoDecimals.text(merge.discounts().discountPct())));
    }

    private static Field field(String key, String label, String keepValue, String mergeValue) {
        return new Field(key, label, blankToNull(keepValue), blankToNull(mergeValue),
                PartyMergeRules.valuesDiffer(keepValue, mergeValue));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String number(Integer n) {
        return n == null ? null : n.toString();
    }

    private static String group(Party party) {
        return party.getGroup() == null ? null : party.getGroup().getName();
    }
}
