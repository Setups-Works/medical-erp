package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import org.springframework.web.multipart.MultipartFile;

@Schema(name = "LogoForm")
public record PrintLogoRequest(@NotNull @Schema(description = "PNG or JPEG image") MultipartFile file) {
}
