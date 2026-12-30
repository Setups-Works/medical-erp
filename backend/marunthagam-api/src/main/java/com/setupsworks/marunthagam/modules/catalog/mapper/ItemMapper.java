package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemImage;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ColdChainPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DiscontinuedPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemHistoryResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemSearchResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemSubstitutesResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerOptionResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.NamedResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitRefResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the schedule's label comes from the platform list, which the services read. */
@Mapper
public interface ItemMapper {

    @Mapping(target = "manufacturerId", source = "item.manufacturer.id")
    @Mapping(target = "manufacturerName", source = "item.manufacturer.name")
    @Mapping(target = "mergedIntoName", source = "item.mergedInto.name")
    ItemResponse toResponse(Item item, String scheduleLabel);

    @Mapping(target = "manufacturerId", source = "item.manufacturer.id")
    @Mapping(target = "manufacturerName", source = "item.manufacturer.name")
    ItemPageResponse.Summary toSummary(Item item, String scheduleLabel);

    @Mapping(target = "manufacturerName", source = "item.manufacturer.name")
    ItemSubstitutesResponse.Substitute toSubstitute(Item item, String scheduleLabel, boolean scheduleDiffers);

    ItemSubstitutesResponse.Source toSubstituteSource(Item item);

    @Mapping(target = "manufacturerName", source = "item.manufacturer.name")
    ItemSearchResponse.Hit toHit(Item item, boolean barcodeMatch);

    @Mapping(target = "manufacturerId", source = "manufacturer.id")
    @Mapping(target = "manufacturerName", source = "manufacturer.name")
    @Mapping(target = "reason", source = "discontinuedReason")
    DiscontinuedPageResponse.Row toDiscontinued(Item item);

    @Mapping(target = "manufacturerName", source = "manufacturer.name")
    @Mapping(target = "storageConditionId", source = "storageCondition.id")
    @Mapping(target = "storageName", source = "storageCondition.name")
    @Mapping(target = "minTempC", source = "storageCondition.minTempC")
    @Mapping(target = "maxTempC", source = "storageCondition.maxTempC")
    ColdChainPageResponse.Row toColdChain(Item item);

    @Mapping(target = "position", source = "place")
    @Mapping(target = "name", source = "originalName")
    ItemImageResponse toImage(ItemImage image);

    ItemResponse.Replacement toReplacement(Item item);

    ItemHistoryResponse toHistory(AuditHistory.Entry entry);

    ManufacturerOptionResponse toOption(Manufacturer manufacturer);

    NamedResponse toNamed(Category category);

    UnitRefResponse toUnitRef(Unit unit);

    /** 10.000 is shown as 10. */
    default String plain(BigDecimal number) {
        return number == null ? null : number.stripTrailingZeros().toPlainString();
    }
}
