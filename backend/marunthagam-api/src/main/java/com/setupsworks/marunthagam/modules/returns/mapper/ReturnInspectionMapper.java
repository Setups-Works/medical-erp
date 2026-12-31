package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionLineResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface ReturnInspectionMapper {

    @Mapping(target = "lineId", source = "line.id")
    @Mapping(target = "returnId", source = "line.salesReturn.id")
    @Mapping(target = "returnNo", source = "line.salesReturn.returnNo")
    @Mapping(target = "returnDate", source = "line.salesReturn.returnDate")
    @Mapping(target = "returnStatus", source = "line.salesReturn.status")
    @Mapping(target = "branchId", source = "line.salesReturn.place.id")
    @Mapping(target = "branchName", source = "line.salesReturn.place.name")
    @Mapping(target = "customerName", source = "line.salesReturn.partyName")
    @Mapping(target = "salesInvoiceNo", source = "line.salesReturn.bill.docNo")
    @Mapping(target = "batchExpiry", source = "line.batch.expiryDate")
    @Mapping(target = "qty", source = "line.qty", qualifiedByName = "money")
    ReturnInspectionLineResponse toLine(SalesReturnLine line, String inspectedByName, boolean canInspect);
}
