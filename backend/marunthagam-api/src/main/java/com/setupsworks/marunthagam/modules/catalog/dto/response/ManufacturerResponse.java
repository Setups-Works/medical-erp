package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code brandCount} / {@code itemCount}: brands made or sold by it, medicines that name it as manufacturer. */
@Schema(name = "Manufacturer")
public record ManufacturerResponse(UUID id, String name, boolean manufacturer, boolean marketer, String gstin,
        String contactPerson, String phone, String email, String address, long brandCount, long itemCount,
        boolean active, Instant updatedAt, long version) {
}
