package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaim;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimLine;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimBranchResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimSupplierResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimTypeResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface SupplierClaimMapper {

    @Mapping(target = "branchId", source = "claim.place.id")
    @Mapping(target = "branchName", source = "claim.place.name")
    @Mapping(target = "supplierId", source = "claim.party.id")
    @Mapping(target = "supplierName", source = "claim.party.name")
    @Mapping(target = "claimedTotal", source = "claim.claimedTotal", qualifiedByName = "money")
    @Mapping(target = "creditAmount", source = "claim.creditAmount", qualifiedByName = "money")
    SupplierClaimSummaryResponse toSummary(SupplierClaim claim, String claimTypeLabel, int lineCount);

    @Mapping(target = "branchId", source = "claim.place.id")
    @Mapping(target = "branchName", source = "claim.place.name")
    @Mapping(target = "supplier", source = "claim.party")
    @Mapping(target = "claimedTotal", source = "claim.claimedTotal", qualifiedByName = "money")
    @Mapping(target = "creditAmount", source = "claim.creditAmount", qualifiedByName = "money")
    SupplierClaimDetailResponse toDetail(SupplierClaim claim, String claimTypeLabel);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "expired", expression = "java(line.getExpiryDate().isBefore(line.getClaim().getDocDate()))")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "qty")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "money")
    @Mapping(target = "amount", source = "amount", qualifiedByName = "money")
    SupplierClaimLineResponse toLine(SupplierClaimLine line);

    SupplierClaimSupplierResponse toSupplier(ReturnParty party);

    SupplierClaimBranchResponse toBranch(BranchSummary branch);

    SupplierClaimTypeResponse toType(LookupItem type);
}
