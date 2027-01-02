package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpiryBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySupplierLineResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.Figures;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.SupplierRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ExpiryMapper {

    @Mapping(target = "qty", source = "row.qty", qualifiedByName = "four")
    @Mapping(target = "mrp", source = "row.mrp", qualifiedByName = "four")
    @Mapping(target = "landedCost", source = "row.landedCost", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    ExpiryBatchResponse toBatch(Row row, long daysToExpiry, BigDecimal value);

    @Mapping(target = "qty", source = "figures.qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "figures.value", qualifiedByName = "four")
    ExpirySummaryResponse toSummary(String window, Figures figures);

    @Mapping(target = "batches", source = "batchCount")
    @Mapping(target = "quantity", source = "qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    ExpirySupplierLineResponse toSupplier(SupplierRow row);
}
