package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.CardTerminal;
import com.setupsworks.marunthagam.modules.sales.dto.response.CardTerminalResponse;

import org.mapstruct.Mapper;

@Mapper
public interface CardTerminalMapper {

    CardTerminalResponse toResponse(CardTerminal terminal, String branchName);
}
