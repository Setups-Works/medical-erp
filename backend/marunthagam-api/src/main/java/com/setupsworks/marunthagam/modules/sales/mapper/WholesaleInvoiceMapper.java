package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.InvoiceCharge;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDraft;
import com.setupsworks.marunthagam.modules.sales.dto.request.WholesaleDispatchRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.CombinedBillDocumentResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceCancelReasonResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleChargeKindResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleChargeResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleDispatchResponse;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface WholesaleInvoiceMapper {

    @Mapping(target = "orderNo", source = "details.orderNo")
    @Mapping(target = "orderDate", source = "details.orderDate")
    @Mapping(target = "lrNo", source = "details.lrNo")
    @Mapping(target = "lrDate", source = "details.lrDate")
    @Mapping(target = "transporterId", source = "details.transporterId")
    @Mapping(target = "transporterName", source = "details.transporterName")
    @Mapping(target = "vehicleNo", source = "details.vehicleNo")
    @Mapping(target = "cases", source = "details.cases")
    @Mapping(target = "weightKg", source = "details.weightKg", qualifiedByName = "plain")
    WholesaleDispatchResponse toDispatch(InvoiceDispatch dispatch);

    InvoiceDraft.Dispatch toTyped(WholesaleDispatchRequest dispatch);

    @Mapping(target = "amount", source = "charge.amount", qualifiedByName = "amount")
    @Mapping(target = "gstRate", source = "charge.gstRate", qualifiedByName = "plain")
    @Mapping(target = "gstAmount", source = "charge.gstAmount", qualifiedByName = "amount")
    WholesaleChargeResponse toCharge(InvoiceCharge.Billed charge, String label);

    @Mapping(target = "date", source = "noteDate")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "amount")
    @Mapping(target = "tax", source = "tax", qualifiedByName = "amount")
    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    CombinedBillDocumentResponse toDocument(InvoiceReadRepository.CreditNote note);

    WholesaleChargeKindResponse toChargeKind(LookupLists.LookupItem option);

    EInvoiceCancelReasonResponse toCancelReason(LookupLists.LookupItem option);
}
