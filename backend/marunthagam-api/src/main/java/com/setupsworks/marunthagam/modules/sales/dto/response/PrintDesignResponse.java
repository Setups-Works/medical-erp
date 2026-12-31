package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code saved} false means these are the defaults. {@code version} is null until saved. */
@Schema(name = "PrintDesign")
public record PrintDesignResponse(String docType, List<String> fields, String terms, int copies, List<String> copyLabels, boolean hasLogo, boolean saved, Long version, Instant updatedAt) {
}
