package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CompositionQuarter")
public record CompositionQuarterResponse(int quarter, LocalDate from, LocalDate to, LocalDate due, List<Gstr3bRowResponse> rows,
        String taxPayable) {
}
