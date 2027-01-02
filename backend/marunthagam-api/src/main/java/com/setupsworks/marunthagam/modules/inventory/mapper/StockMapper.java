package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchStockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchStockTotalsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.PickableBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemMovementResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTotalsResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BatchRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BatchStockRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BatchTotals;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BranchOption;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.ItemHeader;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.MovementRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.PickRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.StockRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.Totals;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockMapper {

    @Mapping(target = "onHandQty", source = "row.onHand", qualifiedByName = "four")
    @Mapping(target = "stockValue", source = "row.stockValue", qualifiedByName = "four")
    StockLineResponse toLine(StockRow row, boolean hasExpired, boolean hasNearExpiry);

    @Mapping(target = "totalValue", source = "value", qualifiedByName = "four")
    @Mapping(target = "totalQty", source = "qty", qualifiedByName = "four")
    StockTotalsResponse toTotals(Totals totals);

    @Mapping(target = "totalValue", source = "value", qualifiedByName = "four")
    @Mapping(target = "totalQty", source = "qty", qualifiedByName = "four")
    BatchStockTotalsResponse toTotals(BatchTotals totals);

    StockBranchResponse toBranch(BranchOption branch);

    StockItemResponse toItem(ItemHeader item);

    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "four")
    @Mapping(target = "ptr", source = "batch.ptr", qualifiedByName = "four")
    @Mapping(target = "purchaseRate", source = "batch.purchaseRate", qualifiedByName = "four")
    @Mapping(target = "landedCost", source = "batch.landedCost", qualifiedByName = "four")
    @Mapping(target = "qty", source = "batch.qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    StockBatchResponse toBatch(BatchRow batch, BigDecimal value, long daysToExpiry, ExpiryState expiryState);

    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "four")
    @Mapping(target = "ptr", source = "batch.ptr", qualifiedByName = "four")
    @Mapping(target = "purchaseRate", source = "batch.purchaseRate", qualifiedByName = "four")
    @Mapping(target = "landedCost", source = "batch.landedCost", qualifiedByName = "four")
    @Mapping(target = "qty", source = "batch.qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    BatchStockLineResponse toBatchLine(BatchStockRow batch, BigDecimal value, long daysToExpiry, ExpiryState expiryState);

    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "four")
    @Mapping(target = "qty", source = "batch.qty", qualifiedByName = "four")
    PickableBatchResponse toPickable(PickRow batch, long daysToExpiry, ExpiryState expiryState);

    @Mapping(target = "qtyChange", source = "qtyChange", qualifiedByName = "four")
    StockItemMovementResponse toMovement(MovementRow movement);
}
