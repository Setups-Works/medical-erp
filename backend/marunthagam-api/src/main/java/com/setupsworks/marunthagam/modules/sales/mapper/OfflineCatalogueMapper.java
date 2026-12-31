package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.catalog.api.DrugReference;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.party.api.OfflineCustomers;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBatchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineCustomerResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineOptionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineSaltPairResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** The parts of the desktop counter's copy. A changed text here changes the hash of every part. */
@Mapper(uses = SalesText.class)
public interface OfflineCatalogueMapper {

    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "plain")
    @Mapping(target = "rate", expression = "java(SalesText.plain(batch.sellingRate() == null ? batch.mrp() : batch.sellingRate()))")
    @Mapping(target = "onHandQty", source = "onHandQty", qualifiedByName = "plain")
    OfflineBatchResponse toBatch(SaleStock.Batch batch);

    OfflineSaltPairResponse toSaltPair(DrugReference.SaltPair pair);

    OfflineOptionResponse toOption(LookupLists.LookupItem option);

    @Mapping(target = "creditLeft", source = "creditLeft", qualifiedByName = "plain")
    @Mapping(target = "maxDiscountPct", source = "maxDiscountPct", qualifiedByName = "plain")
    OfflineCustomerResponse toCustomer(OfflineCustomers.Customer customer);
}
