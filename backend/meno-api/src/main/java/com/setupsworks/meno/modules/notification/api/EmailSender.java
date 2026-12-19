package com.setupsworks.meno.modules.notification.api;

/** Sends one email. Callers send after their transaction commits, so a mail failure never undoes business data. */
public interface EmailSender {

    /** False while no mail server is configured, so a caller can say so instead of pretending a message went out. */
    default boolean enabled() {
        return true;
    }

    void send(OutgoingEmail email);

    /** Plain-text email. Never put passwords in it; links with one-time tokens are fine (they expire). */
    record OutgoingEmail(String to, String subject, String text, String senderName, String replyTo) {

        public OutgoingEmail(String to, String subject, String text) {
            this(to, subject, text, null, null);
        }
    }
}
