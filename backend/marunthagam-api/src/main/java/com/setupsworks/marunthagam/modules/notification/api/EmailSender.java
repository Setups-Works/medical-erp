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

    /**
     * One email. {@code template} names the wording staff manage on /platform/email-templates ({@link #using});
     * {@code subject} and {@code text} are the fallback when that wording can't be read, so a password link always goes
     * out. {@code html} is a finished page and wins over the template. Never put passwords in an email; links with
     * one-time tokens are fine (they expire).
     */
    record OutgoingEmail(String to, String subject, String text, String senderName, String replyTo,
            java.util.List<Attachment> attachments, TemplateUse template, String html) {

        public OutgoingEmail {
            attachments = attachments == null ? java.util.List.of() : java.util.List.copyOf(attachments);
        }

        public OutgoingEmail(String to, String subject, String text, String senderName, String replyTo,
                java.util.List<Attachment> attachments) {
            this(to, subject, text, senderName, replyTo, attachments, null, null);
        }

        public OutgoingEmail(String to, String subject, String text, String senderName, String replyTo) {
            this(to, subject, text, senderName, replyTo, null);
        }

        public OutgoingEmail(String to, String subject, String text) {
            this(to, subject, text, null, null, null);
        }

        /** Sends with the managed wording {@code code}, filled from {@code values} ({@link EmailSender#values}). */
        public OutgoingEmail using(String code, java.util.Map<String, String> values) {
            return using(code, values, null);
        }

        /** The same for an email whose button opens {@code link}. */
        public OutgoingEmail using(String code, java.util.Map<String, String> values, String link) {
            return new OutgoingEmail(to, subject, text, senderName, replyTo, attachments, new TemplateUse(code, values, link), html);
        }

        public OutgoingEmail withHtml(String page) {
            return new OutgoingEmail(to, subject, text, senderName, replyTo, attachments, template, page);
        }
    }

    /** Which managed wording to use, the values for its placeholders and where its button goes (or null). */
    record TemplateUse(String code, java.util.Map<String, String> values, String link) {
    }

    /** Placeholder values as name, value, name, value…; null becomes empty. */
    static java.util.Map<String, String> values(Object... pairs) {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1] == null ? "" : pairs[i + 1].toString());
        }
        return m;
    }

    /** A file sent with the email (an account statement PDF, PTY-13). Keep it small: it travels in the message. */
    record Attachment(String fileName, String contentType, byte[] data) {
    }
}
