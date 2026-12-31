package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.ScheduleRule;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugScheduleResponse;

import org.mapstruct.Mapper;

@Mapper
public interface DrugScheduleMapper {

    /** {@code rule} null = nothing recorded: no values, version 0. */
    DrugScheduleResponse toResponse(String code, String label, ScheduleRule rule, long itemCount);
}
