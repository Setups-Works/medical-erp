package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The active bundles a medicine is a component of (the warning before it is deactivated or discontinued). */
@Schema(name = "ItemBundles")
public record ItemBundlesResponse(UUID itemId, List<Use> items) {

    @Schema(name = "BundleUse")
    public record Use(UUID id, String name, String code) {
    }
}
