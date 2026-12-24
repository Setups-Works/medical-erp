package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Salts of medicines and what the drug reference says about them together (CMP-13). Reference only, for a pharmacist to
 * read. No permission check: the caller checked its own.
 */
public interface DrugReference {

    /** An active medicine of the tenant with its salts, lower case. */
    record Medicine(UUID id, String name, List<String> salts) {
    }

    List<Medicine> medicines(UUID tenantId, Collection<UUID> itemIds);

    /** The leaflet of one medicine names a salt of the other in its interactions section. */
    record Interaction(UUID itemId, UUID otherItemId, String salt, String otherSalt) {
    }

    /**
     * {@code complete} false: a leaflet could not be read (provider off, down or, with {@code cachedOnly}, not fetched
     * before), so an empty list doesn't mean "none known".
     */
    record Interactions(List<Interaction> found, boolean complete) {
    }

    Interactions interactions(List<Medicine> medicines, boolean cachedOnly);

    /** Two salts where the leaflet of {@code salt} names {@code otherSalt} in its interactions section. */
    record SaltPair(String salt, String otherSalt) {
    }

    /** The pairs among these salts that the leaflets already fetched know (DSK-02: checked offline at the counter). */
    List<SaltPair> cachedInteractions(Collection<String> salts);
}
