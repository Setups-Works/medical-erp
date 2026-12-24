package com.setupsworks.marunthagam.modules.notification.api;

/**
 * Sends one WhatsApp message from the business's own approved template (WhatsApp only lets a business start a
 * conversation with a template). Callers send after their transaction commits and only to a person who agreed to receive
 * WhatsApp messages. With no provider configured ({@code meno.whatsapp.provider}, default none) {@link #enabled()} is
 * false and callers say so instead of pretending a message went out.
 */
public interface WhatsAppSender {

    boolean enabled();

    void send(OutgoingWhatsApp message);

    /**
     * {@code to} is E.164 (+91…). {@code template} is the name of an approved template; {@code parameters} fill its
     * numbered placeholders in order. {@code logText} is what a log-only channel may print.
     */
    record OutgoingWhatsApp(String to, String template, java.util.List<String> parameters, String logText, java.util.UUID branchId,
            Document document) {

        public OutgoingWhatsApp(String to, String template, java.util.List<String> parameters, String logText, java.util.UUID branchId) {
            this(to, template, parameters, logText, branchId, null);
        }

        /** A message that belongs to no branch in particular (it shows as "No branch" in the usage report). */
        public OutgoingWhatsApp(String to, String template, java.util.List<String> parameters, String logText) {
            this(to, template, parameters, logText, null, null);
        }

        /** The same message with a PDF attached; null leaves it as text only. */
        public OutgoingWhatsApp with(Document attachment) {
            return new OutgoingWhatsApp(to, template, parameters, logText, branchId, attachment);
        }
    }

    /**
     * A PDF that goes with a message. A linked phone sends it with the message text as its caption. The Cloud API sends
     * it only when the template was registered with a document header; otherwise the text goes alone.
     */
    record Document(String fileName, byte[] content) {
    }
}
