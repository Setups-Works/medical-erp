package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "CardTerminalRequest")
public record CardTerminalRequest(@NotNull(message = "Choose a branch.") UUID branchId,
        @NotBlank(message = "Enter a name for the machine.") @Size(max = 40) String name, @Size(max = 60) String provider,
        @Pattern(regexp = "\\s*|\\s*[A-Za-z0-9]{4,12}\\s*", message = "Enter the machine's ID (TID): 4 to 12 letters and digits. Never a card number.") String terminalCode,
        @NotNull Boolean active) {
}
