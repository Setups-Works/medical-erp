package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.UUID;

/**
 * The Medicine list's filters as a bulk update keeps them (tidied, the schedule in upper case, the status spelled out), so
 * running it again at approval time means the same thing. {@code schedule} NONE = not set yet.
 */
public record BulkItemFilter(String q, UUID manufacturerId, String dosageForm, String schedule, String status) {
}
