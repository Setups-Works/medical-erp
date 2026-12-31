package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code parts}: what the computer already holds; empty for the whole copy. With both hashes (empty text for none yet) the answer has {@code extras}. */
@Schema(name = "OfflineCatalogueChangesRequest")
public record OfflineCatalogueChangesRequest(UUID deviceId, UUID branchId, @NotNull @Size(max = 4096) List<@Valid @NotNull OfflineHeldPartRequest> parts,
        @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String customersHash, @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String returnsHash) {
}
