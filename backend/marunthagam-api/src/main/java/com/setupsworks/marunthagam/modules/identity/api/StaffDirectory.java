package com.setupsworks.marunthagam.modules.identity.api;

import java.util.List;
import java.util.UUID;

/** The active people of a business who hold a permission, by name, to choose one from a list. The caller checks permission. */
public interface StaffDirectory {

    record Person(UUID id, String name, String email) {
    }

    List<Person> withPermission(UUID tenantId, String permission);
}
