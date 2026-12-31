package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the form needs that is data, not code: the states (for the council and the address). */
@Schema(name = "DoctorOptions")
public record DoctorOptionsResponse(List<State> states) {

    @Schema(name = "DoctorState")
    public record State(String code, String name) {
    }
}
