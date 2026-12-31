package com.setupsworks.marunthagam.modules.payment.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionEntry;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Figures;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheet;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheetLine;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetPageResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Collection sheets. Amounts go out with 2 decimals; names come from the modules that own them. */
@Mapper(uses = AmountText.class)
public interface CollectionSheetMapper {

    @Mapping(target = "assigned", source = "figures.assigned", qualifiedByName = "twoDecimals")
    @Mapping(target = "collected", source = "figures.collected", qualifiedByName = "twoDecimals")
    @Mapping(target = "remaining", expression = "java(AmountText.two(figures.remaining()))")
    CollectionSheetPageResponse.Summary toSummary(CollectionSheet sheet, String branchName, String salesmanName,
            int lineCount, Figures figures);

    @Mapping(target = "assigned", source = "figures.assigned", qualifiedByName = "twoDecimals")
    @Mapping(target = "collected", source = "figures.collected", qualifiedByName = "twoDecimals")
    @Mapping(target = "remaining", expression = "java(AmountText.two(figures.remaining()))")
    CollectionSheetDetailResponse toDetail(CollectionSheet sheet, String branchName, String salesmanName,
            Figures figures, List<CollectionSheetDetailResponse.Line> lines,
            List<CollectionSheetDetailResponse.Entry> entries);

    @Mapping(target = "assigned", source = "figures.assigned", qualifiedByName = "twoDecimals")
    @Mapping(target = "collected", source = "figures.collected", qualifiedByName = "twoDecimals")
    @Mapping(target = "remaining", expression = "java(AmountText.two(figures.remaining()))")
    CollectionSheetDetailResponse.Line toLine(CollectionSheetLine line, String customerName, Figures figures);

    @Mapping(target = "amount", source = "entry.amount", qualifiedByName = "twoDecimals")
    CollectionSheetDetailResponse.Entry toEntry(CollectionEntry entry, String invoiceNo, String customerName,
            String recordedByName);
}
