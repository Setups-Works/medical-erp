package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.CreditNotePrint;
import com.setupsworks.marunthagam.modules.returns.domain.RateNoteLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintCopyResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintLineResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface CreditNotePrintMapper {

    CreditNotePrintCopyResponse toCopy(CreditNotePrint copy, String printedByName);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "money")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "money")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "money")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "money")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "money")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "money")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "money")
    @Mapping(target = "total", source = "lineTotal", qualifiedByName = "money")
    CreditNotePrintLineResponse toLine(SalesReturnLine line);

    /** One GST rate of a price difference: there are no goods. */
    @Mapping(target = "itemName", ignore = true)
    @Mapping(target = "batchNo", ignore = true)
    @Mapping(target = "qty", ignore = true)
    @Mapping(target = "rate", ignore = true)
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "money")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "money")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "money")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "money")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "money")
    @Mapping(target = "total", source = "total", qualifiedByName = "money")
    CreditNotePrintLineResponse toLine(RateNoteLine line);
}
