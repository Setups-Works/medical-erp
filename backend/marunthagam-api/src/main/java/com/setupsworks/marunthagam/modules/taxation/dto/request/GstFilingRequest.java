package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GstFilingRequest")
public record GstFilingRequest(UUID companyId,
        @NotNull @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])") String period,
        @NotNull @Pattern(regexp = "GSTR1|GSTR3B") String returnType,
        @NotNull @PastOrPresent LocalDate filedOn, @Size(max = 20) String arn) {
}
