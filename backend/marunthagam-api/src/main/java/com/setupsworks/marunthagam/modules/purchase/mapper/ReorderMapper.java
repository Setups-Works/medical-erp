package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.ReorderFigures;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookEntry;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderBranchResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderRowResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ShortBookEntryResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierItemRateRepository.ItemSource;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ReorderMapper {

    ReorderBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "onHand", source = "figures.onHand", qualifiedByName = "plain")
    @Mapping(target = "onOrder", source = "figures.onOrder", qualifiedByName = "plain")
    @Mapping(target = "minQty", source = "figures.minQty", qualifiedByName = "plain")
    @Mapping(target = "maxQty", source = "figures.maxQty", qualifiedByName = "plain")
    @Mapping(target = "soldQty", source = "figures.soldQty", qualifiedByName = "plain")
    @Mapping(target = "avgDailySale", source = "figures.avgDailySale", qualifiedByName = "asIs")
    @Mapping(target = "reorderPoint", source = "figures.reorderPoint", qualifiedByName = "plain")
    @Mapping(target = "computedMin", source = "figures.computedMin", qualifiedByName = "plain")
    @Mapping(target = "computedMax", source = "figures.computedMax", qualifiedByName = "plain")
    @Mapping(target = "suggestedQty", source = "figures.suggestedQty", qualifiedByName = "plain")
    @Mapping(target = "supplierId", source = "supplier.supplierId")
    @Mapping(target = "supplierName", source = "supplier.supplierName")
    @Mapping(target = "rate", source = "supplier.rate", qualifiedByName = "four")
    @Mapping(target = "shortBookId", source = "entry.id")
    @Mapping(target = "shortBookVersion", source = "shortBookVersion")
    @Mapping(target = "reasons", source = "figures.reasons")
    ReorderRowResponse toRow(PurchaseItem item, ReorderFigures figures, ItemSource supplier, ShortBookEntry entry,
            long shortBookVersion);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    ShortBookEntryResponse toEntry(ShortBookEntry entry);
}
