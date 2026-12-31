package com.setupsworks.marunthagam.modules.payment.mapper;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeBounce;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceipt;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** A bounce together with the receipt whose cheque came back. */
@Mapper(uses = AmountText.class)
public interface ChequeBounceMapper {

    @Mapping(target = ".", source = "receipt.cheque")
    @Mapping(target = "id", source = "bounce.id")
    @Mapping(target = "createdAt", source = "bounce.createdAt")
    @Mapping(target = "receiptDocNo", source = "receipt.docNo")
    @Mapping(target = "amount", source = "receipt.amount", qualifiedByName = "twoDecimals")
    @Mapping(target = "charge", source = "bounce.charge", qualifiedByName = "twoDecimals")
    ChequeBounceResponse toResponse(ChequeBounce bounce, CustomerReceipt receipt, String customerName,
            String reasonLabel);

    ChequeBounceOptionsResponse.Reason toReason(LookupItem reason);
}
