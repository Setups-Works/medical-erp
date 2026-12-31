package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBillResponse;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface OfflineBillMapper {

    /** A bill whose signature failed is never posted again. */
    @Mapping(target = "retryable", expression = "java(\"QUARANTINED\".equals(bill.status()) && bill.signatureOk())")
    OfflineBillResponse toResponse(OfflineBills.Received bill);
}
