package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SavePrintDesignRequest")
public record SavePrintDesignRequest(List<String> fields, String terms, Integer copies, List<String> copyLabels) {
}
