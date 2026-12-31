package com.setupsworks.marunthagam.modules.taxation.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoice;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoice.Site;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoiceLine;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoiceLine.Goods;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TransferInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TransferInvoicePartyResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TransferInvoiceResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceRepository.Place;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceRepository.Sent;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only: whether it can still be cancelled is worked out by the service. */
@Mapper(uses = TwoDecimals.class, imports = TransferInvoicePartyResponse.class)
public interface TransferInvoiceMapper {

    @Mapping(target = "id", source = "invoice.id")
    @Mapping(target = "lines", source = "goods")
    @Mapping(target = "from", expression = "java(new TransferInvoicePartyResponse(invoice.getFromName(), invoice.getFromGstin(), invoice.getFromAddress()))")
    @Mapping(target = "to", expression = "java(new TransferInvoicePartyResponse(invoice.getToName(), invoice.getToGstin(), invoice.getToAddress()))")
    TransferInvoiceResponse toResponse(TransferInvoice invoice, String transferNo, List<TransferInvoiceLine> goods,
            boolean canCancel);

    @Mapping(target = "qty", qualifiedByName = "plain")
    @Mapping(target = "rate", qualifiedByName = "plain")
    @Mapping(target = "gstRate", qualifiedByName = "plain")
    TransferInvoiceLineResponse toLine(TransferInvoiceLine line);

    Site toSite(Place place);

    @Mapping(target = "rate", source = "purchaseRate")
    Goods toGoods(Sent sent);

    /** Without trailing zeros: "12", "7.5". */
    @Named("plain")
    default String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
