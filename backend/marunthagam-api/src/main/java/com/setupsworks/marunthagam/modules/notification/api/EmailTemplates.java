package com.setupsworks.marunthagam.modules.notification.api;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The wording of every email Marunthagam sends, for the staff page /platform/email-templates (platform module). Writes
 * join the caller's transaction, and the caller checks the staff permission and records the change.
 */
public interface EmailTemplates {

    /** A value the sender fills in. {@code required}: the body or subject must keep it. */
    @Schema(name = "EmailTemplateVariable")
    record Variable(String name, String label, String sample, boolean required) {
    }

    /** {@code customised}: staff changed the shipped wording. {@code buttonLabel} is null for an email without a button. */
    @Schema(name = "EmailTemplate")
    record Template(String code, String category, String label, String description, String subject, String heading,
            String body, String buttonLabel, boolean hasButton, boolean customised, List<Variable> variables,
            Instant updatedAt, long version) {
    }

    record Draft(String subject, String heading, String body, String buttonLabel) {
    }

    /** The lines under every email. */
    @Schema(name = "EmailLayout")
    record Layout(String footerText, String supportEmail, long version) {
    }

    /** One finished email: the HTML page and the same words as plain text. */
    @Schema(name = "EmailPreview")
    record Rendered(String subject, String html, String text) {
    }

    List<Template> list();

    Template get(String code);

    /** 400 EMAIL_TEMPLATE_* with {@code field} when the wording can't be used; 409 when {@code version} is old. */
    Template save(String code, long version, Draft draft);

    /** Back to the shipped wording. */
    Template reset(String code, long version);

    Layout layout();

    Layout saveLayout(long version, String footerText, String supportEmail);

    /** The draft with sample values; nothing is saved. */
    Rendered preview(String code, Draft draft);
}
