package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BankEntryClearRequest(@NotEmpty @Size(max = 200) List<@NotNull UUID> entryIds,
        @NotNull LocalDate clearedOn) {
}
