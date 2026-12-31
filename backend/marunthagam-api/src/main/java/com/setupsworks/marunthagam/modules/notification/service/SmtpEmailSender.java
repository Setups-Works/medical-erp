package com.setupsworks.marunthagam.modules.notification.service;

import java.util.Locale;

import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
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
    private final EmailTemplateService templates;

    SmtpEmailSender(ObjectProvider<JavaMailSender> mailSender, MailProperties properties, EmailTemplateService templates,
            @Value("${spring.mail.host:}") String host) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.templates = templates;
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

    /** The business's own footer lines (ADM-20), or blank. */
    private String businessFooter() {
        return com.setupsworks.marunthagam.security.TenantContext.tenantId().map(t -> policies.stream()
                .map(p -> p.emailFooter(t)).filter(f -> !f.isBlank()).findFirst().orElse("")).orElse("");
    }

    /** What goes out: the managed wording, a finished page, or the caller's plain text ({@code html} null). */
    private Rendered content(OutgoingEmail email) {
        String footer = businessFooter();
        if (email.html() == null && email.template() != null) {
            try {
                return templates.render(email.template().code(), email.template().values(), email.template().link(),
                        email.senderName(), footer);
            } catch (RuntimeException e) {
                // Better a plain email than none: it may hold a password link.
                log.error("Email template {} could not be used, sending the plain text", email.template().code(), e);
            }
        }
        return new Rendered(email.subject(), email.html(), footer.isEmpty() ? email.text() : email.text() + "\n\n" + footer);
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
            Rendered content = content(email);
            jakarta.mail.internet.MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime,
                    content.html() != null || !email.attachments().isEmpty(), "UTF-8");
            helper.setFrom(fromHeader(email.senderName()));
            if (email.replyTo() != null && !email.replyTo().isBlank()) {
                helper.setReplyTo(email.replyTo());
            }
            helper.setTo(email.to());
            helper.setSubject(content.subject());
            if (content.html() == null) {
                helper.setText(content.text());
            } else {
                helper.setText(content.text(), content.html());
            }
            for (Attachment a : email.attachments()) {
                helper.addAttachment(a.fileName(), new org.springframework.core.io.ByteArrayResource(a.data()),
                        a.contentType());
            }
            sender.send(mime);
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
