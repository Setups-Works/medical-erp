package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DocumentMasterUpdateRequest")
public record DocumentMasterUpdateRequest(
        @Size(max = 20) @Pattern(regexp = "\\s*[A-Za-z0-9]{0,10}\\s*", message = DocumentMasterText.CODE_MESSAGE) String code,
        @NotBlank(message = "Enter a name.") @Size(max = 200) @Pattern(regexp = DocumentMasterText.NO_CONTROL, message = "Remove special characters.") String name,
        @Size(max = 20) @Pattern(regexp = "[0-9+\\s-]*", message = DocumentMasterText.MOBILE_MESSAGE) String mobile,
        @Size(max = 254) @Email(message = "Enter a valid email address.") String email,
        @Size(max = 10) @Pattern(regexp = "\\s*(\\d{1,3}(\\.\\d{1,2})?)?\\s*", message = DocumentMasterText.COMMISSION_MESSAGE) String commissionPercent,
        @Size(max = 20) String gstin,
        @Size(max = 2000, message = "Keep it under 2000 characters.") String body,
        @NotNull Boolean active,
        @Size(max = 20) String pan) {
}
