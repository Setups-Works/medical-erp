package com.setupsworks.marunthagam.modules.party.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Published (Spring {@code ApplicationEvent}, synchronously inside the merge transaction) when a duplicate supplier
 * or customer is merged into another (Party merge, PTY-31). {@code mergedId} stays in the party table, inactive and
 * pointing at {@code keepId}. EVERY module that stores a party id MUST re-point its rows from {@code mergedId} to
 * {@code keepId} in an {@code @EventListener} (same transaction: the merge and the re-pointing commit or fail
 * together), report how many rows it moved with {@link #moved(String, int)}, and must not touch the document's
 * snapshots (name, GSTIN, address). A listener refuses the merge by throwing a {@code MarunthagamException}.
 *
 * <p>The move counts are collected here so the merge's audit entry can say how many rows moved per table (counts
 * only, no personal data).
 */
public final class PartiesMerged {

    private final UUID tenantId;
    private final String kind;
    private final UUID keepId;
    private final UUID mergedId;
    private final Map<String, Integer> moved = new LinkedHashMap<>();
    private final Map<String, String> labels = new LinkedHashMap<>();

    public PartiesMerged(UUID tenantId, String kind, UUID keepId, UUID mergedId) {
        this.tenantId = tenantId;
        this.kind = kind;
        this.keepId = keepId;
        this.mergedId = mergedId;
    }

    public UUID tenantId() {
        return tenantId;
    }

    /** SUPPLIER, CUSTOMER or RETAILER: both parties are of this type. */
    public String kind() {
        return kind;
    }

    public UUID keepId() {
        return keepId;
    }

    public UUID mergedId() {
        return mergedId;
    }

    /** A listener reports the rows it re-pointed, keyed by table name, with a label for people (zero is not recorded). */
    public void moved(String table, String label, int rows) {
        if (rows > 0) {
            moved.merge(table, rows, Integer::sum);
            labels.putIfAbsent(table, label);
        }
    }

    /** The label each reported table was given. */
    public Map<String, String> movedLabels() {
        return java.util.Collections.unmodifiableMap(labels);
    }

    /** Rows re-pointed per table, in the order the listeners reported them. */
    public Map<String, Integer> movedRows() {
        return java.util.Collections.unmodifiableMap(moved);
    }
}
