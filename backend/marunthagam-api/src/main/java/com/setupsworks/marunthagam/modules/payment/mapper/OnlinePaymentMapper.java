package com.setupsworks.marunthagam.modules.payment.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.CounterPaymentResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.OnlinePaymentResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Online payments as the counter sees them (4 decimals) and as the office does (2 decimals). */
@Mapper(uses = AmountText.class)
public interface OnlinePaymentMapper {

    @Mapping(target = "amount", source = "request.amount", qualifiedByName = "fourDecimals")
    CounterPaymentResponse toCounter(OnlinePaymentRequest request, String image);

    @Mapping(target = "amount", source = "request.amount", qualifiedByName = "twoDecimals")
    @Mapping(target = "billed", source = "request.billed", qualifiedByName = "twoDecimals")
    @Mapping(target = "askedAt", source = "request.createdAt")
    @Mapping(target = "refunded", source = "refunded", qualifiedByName = "twoDecimals")
    @Mapping(target = "refundable", source = "refundable", qualifiedByName = "twoDecimals")
    OnlinePaymentResponse toResponse(OnlinePaymentRequest request, String branchName, BigDecimal refunded,
            BigDecimal refundable, List<OnlinePaymentRefund> refunds, List<OnlinePaymentResponse.Note> notes);

    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    OnlinePaymentResponse.Refund toRefund(OnlinePaymentRefund refund);
}
