package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaim;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimLine;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimBranchResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimCustomerResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimPolicyResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimTypeResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface CustomerClaimMapper {

    @Mapping(target = "branchId", source = "claim.place.id")
    @Mapping(target = "branchName", source = "claim.place.name")
    @Mapping(target = "customerId", source = "claim.party.id")
    @Mapping(target = "customerName", source = "claim.party.name")
    @Mapping(target = "claimedTotal", source = "claim.claimedTotal", qualifiedByName = "money")
    @Mapping(target = "creditAmount", source = "claim.creditAmount", qualifiedByName = "money")
    CustomerClaimSummaryResponse toSummary(CustomerClaim claim, String claimTypeLabel, int lineCount);

    @Mapping(target = "branchId", source = "claim.place.id")
    @Mapping(target = "branchName", source = "claim.place.name")
    @Mapping(target = "customer", source = "claim.party")
    @Mapping(target = "claimedTotal", source = "claim.claimedTotal", qualifiedByName = "money")
    @Mapping(target = "creditAmount", source = "claim.creditAmount", qualifiedByName = "money")
    CustomerClaimDetailResponse toDetail(CustomerClaim claim, String claimTypeLabel);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "qty")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "money")
    @Mapping(target = "amount", source = "amount", qualifiedByName = "money")
    CustomerClaimLineResponse toLine(CustomerClaimLine line);

    CustomerClaimCustomerResponse toCustomer(ReturnParty party);

    CustomerClaimBranchResponse toBranch(BranchSummary branch);

    CustomerClaimTypeResponse toType(LookupItem type);

    CustomerClaimPolicyResponse toPolicy(CustomerClaimRules.Policy policy);
}
