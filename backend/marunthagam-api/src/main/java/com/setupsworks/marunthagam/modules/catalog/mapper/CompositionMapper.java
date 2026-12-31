package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.Composition;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionLine;
import com.setupsworks.marunthagam.modules.catalog.dto.response.CompositionResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the service orders the lines, words the name and looks up the unit labels. */
@Mapper
public interface CompositionMapper {

    @Mapping(target = "name", source = "words")
    @Mapping(target = "lines", source = "ordered")
    CompositionResponse toResponse(Composition composition, String words, List<CompositionResponse.Line> ordered);

    @Mapping(target = "saltId", source = "line.salt.id")
    @Mapping(target = "saltName", source = "line.salt.name")
    @Mapping(target = "unit", source = "line.unitCode")
    CompositionResponse.Line toLine(CompositionLine line, String unitLabel);

    /** Exact text without trailing zeros: 650, 2.5. */
    default String strength(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
