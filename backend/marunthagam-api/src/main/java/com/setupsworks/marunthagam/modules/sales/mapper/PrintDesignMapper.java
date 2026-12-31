package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.PrintDesign;
import com.setupsworks.marunthagam.modules.sales.domain.PrintField;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintDesignResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintFieldResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PrintDesignMapper {

    @Mapping(target = "hasLogo", expression = "java(design.hasLogo())")
    @Mapping(target = "saved", constant = "true")
    PrintDesignResponse toResponse(PrintDesign design);

    PrintFieldResponse toField(PrintField field);
}
