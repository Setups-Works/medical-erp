package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "RenameRequest")
public record RenameLedgerRequest(@NotBlank(message = "Enter a name.") @Size(max = 120) String name) {
}
