package com.setupsworks.marunthagam.modules.sync.api;

import java.util.UUID;

/**
 * Posts one kind of document a computer made offline, other than a bill (a sales return). The receiver has already checked
 * the signature, the computer, its branch and the date. The same key posts once.
 */
public interface OfflineDocumentPoster {

    record Posted(UUID id, String docNo) {
    }

    /** The {@code kind} in the signed payload. */
    String kind();

    /** Refuses a sender without the permission for this kind. */
    void authorise();

    /** The branch the document is for; null when the payload can't be read as this kind. */
    UUID branchOf(String payload);

    /**
     * @param reviewed a manager has seen why it was held back: post it at the server's figures and, if its own number can't be
     *                 used, with one of the branch's
     */
    Posted post(OfflineBills.Envelope document, boolean reviewed);
}
