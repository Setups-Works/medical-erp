package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The drug reference panel (CAT-21); {@code available} is false when no source answered. */
@Schema(name = "DrugReferencePanel")
public record DrugReferenceResponse(boolean available, String source, List<Salt> salts) {

    /** {@code usName} is the name searched; {@code leaflet} null when the source has none or did not answer. */
    @Schema(name = "DrugSalt")
    public record Salt(String salt, String usName, Leaflet leaflet) {
    }

    @Schema(name = "DrugLeaflet")
    public record Leaflet(String setId, List<String> genericNames, String indications, String dosage,
            String boxedWarning, String warnings, String contraindications, String interactions, String pregnancy,
            String storage, String effectiveDate) {
    }
}
