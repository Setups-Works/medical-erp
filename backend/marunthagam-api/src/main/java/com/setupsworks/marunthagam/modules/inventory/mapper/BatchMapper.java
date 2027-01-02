package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchMovementResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchRecallLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.SameBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries.Batch;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries.Movement;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchRecallQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface BatchMapper {

    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "four")
    @Mapping(target = "ptr", source = "batch.ptr", qualifiedByName = "four")
    @Mapping(target = "purchaseRate", source = "batch.purchaseRate", qualifiedByName = "four")
    @Mapping(target = "landedCost", source = "batch.landedCost", qualifiedByName = "four")
    @Mapping(target = "qty", source = "batch.qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    BatchDetailResponse toDetail(Batch batch, BigDecimal value, long daysToExpiry, ExpiryState expiryState, List<SameBatchResponse> elsewhere);

    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "four")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "four")
    SameBatchResponse toSame(Batch batch);

    @Mapping(target = "qtyChange", source = "qtyChange", qualifiedByName = "four")
    BatchMovementResponse toMovement(Movement movement);

    @Mapping(target = "mrp", source = "row.mrp", qualifiedByName = "four")
    @Mapping(target = "qty", source = "row.qty", qualifiedByName = "four")
    BatchRecallLineResponse toRecall(Row row, ExpiryState expiryState);
}
