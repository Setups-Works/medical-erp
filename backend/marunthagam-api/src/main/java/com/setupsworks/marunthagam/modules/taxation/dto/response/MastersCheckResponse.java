package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "MastersCheck")
public record MastersCheckResponse(LocalDate checkedOn, long itemsWithoutHsnCount, List<ItemWithoutHsnResponse> itemsWithoutHsn,
        List<UnratedHsnResponse> unratedHsns, List<PartyIssueResponse> partyIssues) {
}
