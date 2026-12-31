package com.setupsworks.marunthagam.modules.sync.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Device signatures and the register of received offline bills (SEC-02). Posting itself belongs to sales. */
public interface OfflineBills {

    /** What a device sent: {@code payload} is the exact JSON text that was signed. */
    record Envelope(UUID deviceId, UUID key, Instant issuedAt, String payload, String signature, String kind) {

        public Envelope(UUID deviceId, UUID key, Instant issuedAt, String payload, String signature) {
            this(deviceId, key, issuedAt, payload, signature, BILL);
        }
    }

    /** What the document is; anything but a bill is posted by an {@link OfflineDocumentPoster}. */
    String BILL = "BILL";

    /** @param refusal null when the signature is good and the device may still bill */
    record Check(boolean signatureOk, UUID branchId, String refusal, String refusalText) {
    }

    record Received(UUID id, UUID deviceId, UUID branchId, Instant issuedAt, String payload, boolean signatureOk,
            String status, String reasonCode, String reasonText, UUID invoiceId, String docNo, String resolution,
            Instant receivedAt, String kind) {
    }

    Check check(Envelope envelope);

    /** The branch of an active computer of this business, noting that it has just synced; empty for any other id. */
    Optional<UUID> syncedBranch(UUID deviceId);

    Optional<Received> find(UUID key);

    /** Records a bill that posted (also turns a quarantined one into posted after a successful retry). */
    Received posted(Envelope envelope, Check check, UUID invoiceId, String docNo);

    /** Keeps the bill aside and tells the people who manage devices. */
    Received quarantined(Envelope envelope, Check check, String reasonCode, String reasonText);

    Received dismiss(UUID key, String resolution);

    List<Received> list(String status);
}
