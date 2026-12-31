package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckScanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckRepository.CheckRow;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckScanRepository.ScanRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface DispatchCheckMapper {

    DispatchCheckSummaryResponse toSummary(CheckRow row);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "quantity")
    DispatchCheckScanResponse toScan(ScanRow row);
}
