package com.setupsworks.marunthagam.modules.notification.service;

import java.util.Locale;

import com.setupsworks.marunthagam.modules.notification.api.EmailSender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * SMTP via Spring's JavaMailSender (Mailpit locally, any SMTP relay in the cloud). With no MENO_MAIL_HOST the
 * message is not sent and only the recipient's domain and the subject are logged (never the body: it can hold a
 * one-time link). Failures are logged, not thrown: the user can ask for the email again.
 */
@Service
class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final MailProperties properties;
    private final String host;

    SmtpEmailSender(ObjectProvider<JavaMailSender> mailSender, MailProperties properties,
            @Value("${spring.mail.host:}") String host) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.host = host;
    }

    @Override
    public boolean enabled() {
        return host != null && !host.isBlank() && mailSender.getIfAvailable() != null;
    }

    private java.util.List<com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy> policies = java.util.List.of();

    @org.springframework.beans.factory.annotation.Autowired
    void setPolicies(java.util.List<com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy> policies) {
        this.policies = policies;
    }

    private String withFooter(String text) {
        String footer = com.setupsworks.marunthagam.security.TenantContext.tenantId().map(t -> policies.stream()
                .map(p -> p.emailFooter(t)).filter(f -> !f.isBlank()).findFirst().orElse("")).orElse("");
        return footer.isEmpty() ? text : text + "\n\n" + footer;
    }

    /** PLT-38: a practice copy sends nothing. */
    private boolean blocked() {
        return com.setupsworks.marunthagam.security.TenantContext.tenantId()
                .map(t -> policies.stream().anyMatch(p -> p.blocked(t))).orElse(false);
    }

    @Override
    public void send(OutgoingEmail email) {
        trySend(email);
    }

    @Override
    public boolean trySend(OutgoingEmail email) {
        if (blocked()) {
            return false;
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (host == null || host.isBlank() || sender == null) {
            log.warn("Email '{}' to *@{} not sent: set MENO_MAIL_HOST to enable SMTP", email.subject(),
                    domainOf(email.to()));
            return false;
        }
        try {
            if (email.attachments().isEmpty()) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromHeader(email.senderName()));
                if (email.replyTo() != null && !email.replyTo().isBlank()) {
                    message.setReplyTo(email.replyTo());
                }
                message.setTo(email.to());
                message.setSubject(email.subject());
                message.setText(withFooter(email.text()));
                sender.send(message);
            } else {
                jakarta.mail.internet.MimeMessage mime = sender.createMimeMessage();
                org.springframework.mail.javamail.MimeMessageHelper helper =
                        new org.springframework.mail.javamail.MimeMessageHelper(mime, true, "UTF-8");
                helper.setFrom(fromHeader(email.senderName()));
                if (email.replyTo() != null && !email.replyTo().isBlank()) {
                    helper.setReplyTo(email.replyTo());
                }
                helper.setTo(email.to());
                helper.setSubject(email.subject());
                helper.setText(withFooter(email.text()));
                for (Attachment a : email.attachments()) {
                    helper.addAttachment(a.fileName(), new org.springframework.core.io.ByteArrayResource(a.data()),
                            a.contentType());
                }
                sender.send(mime);
            }
            log.info("Email '{}' sent to *@{}", email.subject(), domainOf(email.to()));
            return true;
        } catch (MailException | jakarta.mail.MessagingException e) {
            log.error("Email '{}' to *@{} failed: {}", email.subject(), domainOf(email.to()), e.getMessage());
            return false;
        }
    }

    /** The business's sender name in front of Marunthagam's own address (we never send from the business's domain). The name was checked when it was saved; a name that could break the header is dropped. */
    private String fromHeader(String senderName) {
        String from = properties.from();
        if (senderName == null || senderName.isBlank() || !senderName.matches("[^<>\"@,;:\\p{Cntrl}]+")) {
            return from;
        }
        int open = from.indexOf('<');
        int close = from.lastIndexOf('>');
        String address = open >= 0 && close > open ? from.substring(open + 1, close) : from;
        return senderName.trim() + " <" + address + ">";
    }

    private static String domainOf(String address) {
        int at = address == null ? -1 : address.indexOf('@');
        return at < 0 ? "?" : address.substring(at + 1).toLowerCase(Locale.ROOT);
    }
}
