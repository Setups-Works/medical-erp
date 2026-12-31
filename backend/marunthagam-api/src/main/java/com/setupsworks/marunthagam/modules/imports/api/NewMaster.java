package com.setupsworks.marunthagam.modules.imports.api;

/** A master record a row would create when the job may create missing ones (CAT-29), e.g. {@code MANUFACTURER}. */
public record NewMaster(String kind, String name) {
}
