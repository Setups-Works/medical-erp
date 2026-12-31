package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXCopyResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXReceiptResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleXCopyRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ScheduleXMapper {

    ScheduleXCopyResponse toCopy(ScheduleXCopyRepository.CopyRow row);

    @Mapping(target = "date", source = "day")
    ScheduleXReceiptResponse toReceipt(ScheduleXCopyRepository.ReceiptRow row);
}
