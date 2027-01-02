package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxBillResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxBranchResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxRateChangeResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PurchaseInboxMapper {

    @Mapping(target = "hasFile", expression = "java(bill.getAttachmentId() != null)")
    InboxBillResponse toBill(PurchaseInboxBill bill, String supplierName);

    InboxRateChangeResponse toRateChange(PurchaseInboxBill.RateChange change);

    InboxBranchResponse toBranch(BranchSummary branch);
}
