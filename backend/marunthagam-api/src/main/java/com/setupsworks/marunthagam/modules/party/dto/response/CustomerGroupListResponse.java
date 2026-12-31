package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CustomerGroups")
public record CustomerGroupListResponse(List<CustomerGroupResponse> groups) {
}
