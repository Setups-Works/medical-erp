package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDefaults;
import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemProfileResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.NamedResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitRefResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: labels, the GST in force, suppliers and warehouses are looked up by the service. */
@Mapper
public interface ItemProfileMapper {

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "gst", source = "gstInForce")
    @Mapping(target = "barcodes", source = "itemBarcodes")
    @Mapping(target = "defaults", source = "itemDefaults")
    ItemProfileResponse toResponse(Item item, String departmentLabel, String natureLabel,
            ItemProfileResponse.Gst gstInForce, int maxBarcodes, List<BarcodeResponse> itemBarcodes,
            ItemProfileResponse.Defaults itemDefaults);

    @Mapping(target = "preferredSuppliers", source = "suppliers")
    @Mapping(target = "defaultInWarehouse", source = "inWarehouse")
    @Mapping(target = "defaultOutWarehouse", source = "outWarehouse")
    ItemProfileResponse.Defaults toDefaults(ItemDefaults values, List<ItemProfileResponse.Supplier> suppliers,
            NamedResponse inWarehouse, NamedResponse outWarehouse);

    @Mapping(target = "source", source = "origin")
    @Mapping(target = "taxRateId", source = "applied.id")
    @Mapping(target = "rate", source = "applied.rate")
    @Mapping(target = "cess", source = "applied.cess")
    @Mapping(target = "taxInclusive", source = "inclusive")
    ItemProfileResponse.Gst toGst(String origin, TaxRateDirectory.Rate applied, boolean inclusive);

    NamedResponse toNamed(Category category);

    NamedResponse toNamed(StorageCondition storageCondition);

    UnitRefResponse toUnitRef(Unit unit);

    /** Percentages always show two decimals. */
    default String percent(BigDecimal number) {
        return number == null ? null : number.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
