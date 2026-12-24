package com.setupsworks.marunthagam.common.crypto;

import java.util.UUID;

/**
 * One vault of encrypted fields as the security policies page sees it (PLT-36): is it set up, which key is active, how many rows are not under the active key (or not encrypted yet), and a way to move them. A module that
 * keeps sealed fields registers a bean of this interface; the page needs no change. Rotation never touches the data keys: it only re-wraps each row's data key under the active key, so nothing is re-encrypted in bulk.
 */
public interface VaultTask {

    /** Upper-case code, for example PAYMENT. */
    String vault();

    /** What it holds, in words (Bank account numbers). */
    String label();

    boolean ready();

    /** The key id new rows are sealed with; empty when none is set. */
    String activeKeyId();

    /** Rows of this business not under the active key, plus rows that should be sealed and are not. */
    long stale(UUID tenantId);

    /** Moves those rows under the active key (sealing the unsealed ones); returns how many moved. Runs in the caller's tenant context. */
    long rotate(UUID tenantId);
}
