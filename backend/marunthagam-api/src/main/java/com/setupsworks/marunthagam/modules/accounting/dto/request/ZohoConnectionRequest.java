package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The secrets are stored encrypted and never sent back. */
@Schema(name = "ZohoConnectionRequest")
public record ZohoConnectionRequest(@NotBlank @Pattern(regexp = "[0-9]{1,40}") String organisationId,
        @NotBlank @Size(max = 120) String clientId, @NotBlank @Size(max = 200) String clientSecret,
        @NotBlank @Size(max = 200) String refreshToken, boolean enabled) {

    /** Without the secrets: a record's own text would show them in a log. */
    @Override
    public String toString() {
        return "ZohoConnectionRequest[organisationId=" + organisationId + ", enabled=" + enabled + "]";
    }
}
