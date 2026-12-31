package com.setupsworks.marunthagam.modules.notification.api;

/**
 * Sends one SMS. Callers send after their transaction commits, so an SMS failure never undoes business data.
 * The provider is configuration ({@code meno.sms.provider}); with none configured {@link #enabled()} is false and
 * callers answer {@code NOTIFICATION_CHANNEL_DISABLED} instead of pretending a message went out.
 */
public interface SmsSender {

    boolean enabled();

    /**
     * True when one of Marunthagam's own messages of this kind can really go out. A provider that sends only DLT-registered text
     * needs that kind's template id in {@code meno.sms.platform}; without it the caller answers as if SMS were off.
     */
    default boolean ready(String kind) {
        return enabled();
    }

    String VERIFICATION = "VERIFICATION";
    String INVITATION = "INVITATION";
    String ALERT = "ALERT";
    String PAYMENT_REMINDER = "PAYMENT_REMINDER";

    void send(OutgoingSms sms);

    /**
     * {@code to} is E.164 (+91…). Text must fit an approved (DLT) template once a real provider is used.
     * {@code senderId}, {@code entityId} and {@code templateId} are the DLT sender header, principal entity id and registered template id of a business's own message; {@code kind} names one of Marunthagam's own messages instead, whose ids are configuration.
     * {@code logText} is what a log-only channel may print: the full text by default (local OTP codes), or a
     * version without secrets the caller builds when the text carries a link token (it must not be derived
     * from the token).
     */
    record OutgoingSms(String to, String text, String logText, String senderId, String entityId, String templateId, String kind) {

        public OutgoingSms(String to, String text, String logText, String senderId, String entityId, String templateId) {
            this(to, text, logText, senderId, entityId, templateId, null);
        }

        /** One of Marunthagam's own messages ({@link SmsSender#VERIFICATION} and the others). */
        public static OutgoingSms platform(String kind, String to, String text, String logText) {
            return new OutgoingSms(to, text, logText, null, null, null, kind);
        }

        public OutgoingSms(String to, String text, String logText) {
            this(to, text, logText, null, null, null, null);
        }

        public OutgoingSms(String to, String text) {
            this(to, text, text);
        }
    }
}
