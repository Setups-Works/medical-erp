package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalQueries.Line;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockJournalMapper {

    StockJournalSummaryResponse toSummary(Header header);

    StockJournalBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "four")
    @Mapping(target = "unitCost", source = "unitCost", qualifiedByName = "four")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "four")
    StockJournalLineResponse toLine(Line line);

    StockJournalDetailResponse toDetail(Header header, List<StockJournalLineResponse> lines);
}
