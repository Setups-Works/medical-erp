package com.setupsworks.marunthagam.modules.notification.api;

/** Sends one email. Callers send after their transaction commits, so a mail failure never undoes business data. */
public interface EmailSender {

    /** False while no mail server is configured, so a caller can say so instead of pretending a message went out. */
    default boolean enabled() {
        return true;
    }

    void send(OutgoingEmail email);

    /** Sends and says whether the mail server took it, for a caller that keeps a record of what went out. */
    default boolean trySend(OutgoingEmail email) {
        send(email);
        return enabled();
    }

    /** Plain-text email. Never put passwords in it; links with one-time tokens are fine (they expire). */
    record OutgoingEmail(String to, String subject, String text, String senderName, String replyTo,
            java.util.List<Attachment> attachments) {

        public OutgoingEmail {
            attachments = attachments == null ? java.util.List.of() : java.util.List.copyOf(attachments);
        }

        public OutgoingEmail(String to, String subject, String text, String senderName, String replyTo) {
            this(to, subject, text, senderName, replyTo, null);
        }

        public OutgoingEmail(String to, String subject, String text) {
            this(to, subject, text, null, null, null);
        }
    }

    /** A file sent with the email (an account statement PDF, PTY-13). Keep it small: it travels in the message. */
    record Attachment(String fileName, String contentType, byte[] data) {
    }
}
