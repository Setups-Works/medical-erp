package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;

/**
 * Everything a person can change on an {@link Item} apart from what it is filed under ({@link ItemGroups}), already
 * trimmed (blank = null) and the schedule upper-case. Only {@code name} is always set.
 */
public record ItemDetails(String code, String name, String printName, String brand, String genericName,
        String composition, Manufacturer manufacturer, String dosageForm, String packType, BigDecimal packQuantity,
        String packLabel, String schedule, Boolean rxRequired, String hsnCode, boolean active, String marketedBy) {
}
