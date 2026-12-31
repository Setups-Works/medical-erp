package com.setupsworks.marunthagam.modules.catalog.domain;

/** The masters a medicine is filed under; each is null when not set. */
public record ItemGroups(Category category, Category therapeuticClass, Unit packUnit) {

    public static final ItemGroups NONE = new ItemGroups(null, null, null);
}
