package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Layout;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Template;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * /platform/email-templates: staff read and change the wording of every email (platform.email.manage). The wording and
 * its rules belong to the notification module; this side checks the permission and writes the platform_change row.
 */
@Service
public class EmailTemplateAdminService {

    static final String MANAGE = "platform.email.manage";

    private final EmailTemplates templates;
    private final EmailSender emails;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;

    EmailTemplateAdminService(EmailTemplates templates, EmailSender emails, ReleaseStore changes, PlatformAccess access,
            Clock clock) {
        this.templates = templates;
        this.emails = emails;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Template> list() {
        access.require(MANAGE);
        return templates.list();
    }

    @Transactional(readOnly = true)
    public Layout layout() {
        access.require(MANAGE);
        return templates.layout();
    }

    public boolean sendingEnabled() {
        return emails.enabled();
    }

    @Transactional
    public Template save(String code, long version, Draft draft) {
        access.require(MANAGE);
        Template saved = templates.save(code, version, draft);
        log("EMAIL_TEMPLATE_UPDATE", code, "Changed the email \"" + saved.label() + "\"");
        return saved;
    }

    @Transactional
    public Template reset(String code, long version) {
        access.require(MANAGE);
        Template saved = templates.reset(code, version);
        log("EMAIL_TEMPLATE_RESET", code, "Put back the original wording of the email \"" + saved.label() + "\"");
        return saved;
    }

    @Transactional
    public Layout saveLayout(long version, String footerText, String supportEmail) {
        access.require(MANAGE);
        Layout saved = templates.saveLayout(version, footerText, supportEmail);
        log("EMAIL_LAYOUT_UPDATE", "layout", "Changed the lines under every email");
        return saved;
    }

    @Transactional(readOnly = true)
    public Rendered preview(String code, Draft draft) {
        access.require(MANAGE);
        return templates.preview(code, draft);
    }

    /** Sends the draft with sample values. Not one transaction: the mail server is not waited for with a connection held. */
    public void sendTest(String code, Draft draft, String to) {
        access.require(MANAGE);
        if (!emails.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EMAIL_NOT_CONFIGURED", "Email isn't set up on this server, so nothing can be sent.");
        }
        Rendered r = templates.preview(code, draft);
        if (!emails.trySend(new OutgoingEmail(to.strip(), "[Test] " + r.subject(), r.text()).withHtml(r.html()))) {
            throw new MarunthagamException(HttpStatus.BAD_GATEWAY, "EMAIL_SEND_FAILED", "The test email could not be sent. Try again.");
        }
    }

    private void log(String action, String subject, String summary) {
        changes.logChange(access.requireUserId(), action, subject, summary, clock.instant());
    }
}
