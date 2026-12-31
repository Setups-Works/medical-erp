package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

/** {@code days}: 1 Monday to 7 Sunday. */
@Schema(name = "FleetShift")
public record FleetShiftResponse(UUID id, String name, @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:00") LocalTime startsAt,
        @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "18:00") LocalTime endsAt, List<Integer> days,
        boolean active, long version) {
}
