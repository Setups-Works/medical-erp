package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

@Schema(name = "PosWalkInRequest")
public record PosWalkInRequest(@Size(max = 10) String mobile, @Min(0) @Max(130) Integer age, @Size(max = 10) String gender,
        @Size(max = 300) String address, boolean consent) {
}
