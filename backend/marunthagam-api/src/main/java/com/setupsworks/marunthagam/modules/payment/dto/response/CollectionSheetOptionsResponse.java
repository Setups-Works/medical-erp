package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionSheetOptions")
public record CollectionSheetOptionsResponse(List<Branch> branches, List<Salesman> salesmen, List<String> statuses,
        int maxLines, int notesMaxLength, int referenceMaxLength, int entryNoteMaxLength, int reasonMaxLength,
        LocalDate today) {

    @Schema(name = "CollectionBranchOption")
    public record Branch(UUID id, String name, boolean headOffice) {
    }

    @Schema(name = "CollectionSalesmanOption")
    public record Salesman(UUID id, String code, String name) {
    }
}
