package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

/** The Medicine list's filters; limits follow the list's own parameters. {@code status} null = ACTIVE. */
@Schema(name = "FilterRequest")
public record BulkFilterRequest(
        @Size(max = 100) String q,
        UUID manufacturerId,
        @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) String dosageForm,
        @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
        ItemStatusFilter status) {
}
