package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.UUID;

/**
 * Published (Spring {@code ApplicationEvent}, inside the merge transaction) when a duplicate medicine is merged into
 * another (Item merge, CAT-11). {@code mergedId} stays in the item table, inactive and pointing at {@code keepId}.
 * Every module that references a medicine (stock, batches, prices, purchase, sales) MUST re-point its rows from
 * {@code mergedId} to {@code keepId} in a {@code @TransactionalEventListener(phase = BEFORE_COMMIT)}, so the merge and
 * the re-pointing commit together. No such module exists yet.
 */
public record ItemsMerged(UUID tenantId, UUID keepId, UUID mergedId) {
}
