package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Barcode;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface BarcodeMapper {

    @Mapping(target = "itemId", source = "barcode.item.id")
    @Mapping(target = "itemName", source = "barcode.item.name")
    @Mapping(target = "itemCode", source = "barcode.item.code")
    @Mapping(target = "itemActive", source = "barcode.item.active")
    BarcodeResponse toResponse(Barcode barcode, String kindLabel);
}
