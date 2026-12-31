package com.setupsworks.marunthagam.modules.compliance.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.compliance.domain.StockDestruction;
import com.setupsworks.marunthagam.modules.compliance.domain.StockDestructionLine;
import com.setupsworks.marunthagam.modules.compliance.domain.StockDestructionWitness;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DestructionLineResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DestructionSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DestructionWitnessResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.StockDestructionResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: quantities arrive as text with 3 decimals, labels from the option lists. */
@Mapper
public interface StockDestructionMapper {

    @Mapping(target = "totalQty", source = "totalQty")
    DestructionSummaryResponse toSummary(StockDestruction destruction, String branchName, int lineCount, String totalQty);

    @Mapping(target = "totalQty", source = "totalQty")
    @Mapping(target = "lines", source = "lines")
    @Mapping(target = "witnesses", source = "destruction.witnesses")
    StockDestructionResponse toResponse(StockDestruction destruction, String branchName, String reasonLabel,
            String methodLabel, String totalQty, List<DestructionLineResponse> lines);

    @Mapping(target = "qty", source = "qty")
    DestructionLineResponse toLine(StockDestructionLine line, String qty);

    DestructionWitnessResponse toWitness(StockDestructionWitness witness);
}
