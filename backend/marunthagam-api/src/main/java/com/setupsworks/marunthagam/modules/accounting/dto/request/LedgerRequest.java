package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A blank code is made for the caller. */
public record LedgerRequest(@Size(max = 20) String code,
        @NotBlank(message = "Enter the ledger's name.") @Size(max = 120) String name,
        @NotBlank(message = "Choose what kind of ledger this is.") @Size(max = 20) String kind, UUID groupId) {
}
