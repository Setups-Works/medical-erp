package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheck;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Row;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckScan;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseRack;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckRackResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckRowResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckScanResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface GrnCheckMapper {

    @Mapping(target = "receiptId", source = "receipt.id")
    @Mapping(target = "receiptNo", source = "receipt.docNo")
    @Mapping(target = "supplierName", source = "receipt.supplier.name")
    GrnCheckSummaryResponse toSummary(GrnCheck check);

    @Mapping(target = "id", source = "check.id")
    @Mapping(target = "receiptId", source = "check.receipt.id")
    @Mapping(target = "receiptNo", source = "check.receipt.docNo")
    @Mapping(target = "receiptStatus", source = "check.receipt.status")
    @Mapping(target = "supplierName", source = "check.receipt.supplier.name")
    @Mapping(target = "status", source = "check.status")
    @Mapping(target = "version", source = "check.version")
    GrnCheckDetailResponse toDetail(GrnCheck check, String completedByName, boolean allMatch, List<String> checkers,
            List<GrnCheckRowResponse> rows, List<GrnCheckScanResponse> scans, List<GrnCheckRackResponse> racks);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "expected", source = "row.expected", qualifiedByName = "three")
    @Mapping(target = "scanned", source = "row.scanned", qualifiedByName = "three")
    GrnCheckRowResponse toRow(Row row, PurchaseItem item, String batchNo, List<String> racks);

    @Mapping(target = "itemId", source = "scan.item.id")
    @Mapping(target = "itemCode", source = "scan.item.code")
    @Mapping(target = "itemName", source = "scan.item.name")
    @Mapping(target = "qty", source = "scan.qty", qualifiedByName = "three")
    @Mapping(target = "rackId", source = "scan.rack.id")
    @Mapping(target = "rackCode", source = "scan.rack.code")
    GrnCheckScanResponse toScan(GrnCheckScan scan, String scannedByName);

    GrnCheckRackResponse toRack(PurchaseRack rack);
}
