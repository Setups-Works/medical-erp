package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the form needs that is data, not code: states, branches, logins and the limits. */
@Schema(name = "PharmacistOptions")
public record PharmacistOptionsResponse(List<State> states, List<Branch> branches, List<Login> logins, Limits limits) {

    @Schema(name = "PharmacistState")
    public record State(String code, String name) {
    }

    @Schema(name = "PharmacistBranch")
    public record Branch(UUID id, String name, String code) {
    }

    /** A person who signs in, to link a pharmacist to; only given to someone who may change pharmacists. */
    @Schema(name = "PharmacistLogin")
    public record Login(UUID id, String name) {
    }

    @Schema(name = "PharmacistLimits")
    public record Limits(int nameMax, int regNoMax, int qualificationMax, int notesMax, int expiryWarningDays,
            int minSearchLength, LocalDate earliestValidUntil, LocalDate latestValidUntil) {
    }
}
