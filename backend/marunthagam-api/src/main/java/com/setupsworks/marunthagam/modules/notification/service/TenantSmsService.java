package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.repository.SmsStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link TenantSms}: a business's SMS through its own DLT registration (NTF-04). Sending needs the business to have switched SMS on with a sender header and entity id, Marunthagam to have an SMS
 * transport, and a live registered template for the purpose; the text is that template with each {@code {#var#}} filled by a value of at most {@code meno.sms.dlt.variable-max} characters, so
 * a message that would not match its DLT template is refused here instead of being dropped by the operator. Every attempt is logged (number masked) and the last result kept for the page.
 */
@Service
class TenantSmsService implements TenantSms {

    static final String PLACEHOLDER = "{#var#}";
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final SmsStore store;
    private final SmsSender sender;
    private final SmsProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    TenantSmsService(SmsStore store, SmsSender sender, SmsProperties properties, PlatformTransactionManager txm, Clock clock) {
        this.store = store;
        this.sender = sender;
        this.properties = properties;
        this.tx = new TransactionTemplate(txm);
        // Callers send after their commit, when joining their finished transaction would lose the log row.
        this.tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @Override
    public boolean ready(String purpose) {
        UUID tenantId = TenantContext.requireTenantId();
        Boolean ok = tx.execute(s -> sender.enabled() && store.setting(tenantId).filter(x -> x.enabled() && x.senderId() != null && x.entityId() != null).isPresent() && store.liveTemplate(tenantId, purpose).isPresent());
        return Boolean.TRUE.equals(ok);
    }

    @Override
    public Result send(String purpose, String toE164, List<String> values) {
        UUID tenantId = TenantContext.requireTenantId();
        record Plan(SmsStore.Setting setting, SmsStore.Template template) {
        }
        Plan plan = tx.execute(s -> store.setting(tenantId).filter(x -> x.enabled() && x.senderId() != null && x.entityId() != null)
                .flatMap(x -> store.liveTemplate(tenantId, purpose).map(tpl -> new Plan(x, tpl))).orElse(null));
        if (plan == null || !sender.enabled()) {
            return result(tenantId, purpose, null, toE164, "FAILED", plan == null ? "SMS is not set up for this purpose." : "Marunthagam has no SMS provider yet.");
        }
        String text;
        try {
            text = render(plan.template().body(), values);
        } catch (IllegalArgumentException e) {
            return result(tenantId, purpose, plan.template().id(), toE164, "FAILED", e.getMessage());
        }
        try {
            sender.send(new SmsSender.OutgoingSms(toE164, text, text, plan.setting().senderId(), plan.setting().entityId(), plan.template().dltTemplateId()));
        } catch (RuntimeException e) {
            return result(tenantId, purpose, plan.template().id(), toE164, "FAILED", cut(e.getMessage() == null ? "The SMS could not be sent." : e.getMessage()));
        }
        return result(tenantId, purpose, plan.template().id(), toE164, "SENT", null);
    }

    /** The template with every {#var#} replaced in order; the value count must match, and each value is short and one line. */
    String render(String body, List<String> values) {
        int slots = (body.length() - body.replace(PLACEHOLDER, "").length()) / PLACEHOLDER.length();
        if (values.size() != slots) {
            throw new IllegalArgumentException("The template has " + slots + " variables but " + values.size() + " values were given.");
        }
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (String v : values) {
            if (v == null || v.isBlank() || v.length() > properties.dlt().variableMax() || CONTROL.matcher(v).find()) {
                throw new IllegalArgumentException("A variable is empty or longer than " + properties.dlt().variableMax() + " characters.");
            }
            int at = body.indexOf(PLACEHOLDER, from);
            out.append(body, from, at).append(v.strip());
            from = at + PLACEHOLDER.length();
        }
        return out.append(body.substring(from)).toString();
    }

    private Result result(UUID tenantId, String purpose, UUID templateId, String to, String status, String error) {
        var now = clock.instant();
        tx.executeWithoutResult(s -> {
            store.addLog(tenantId, purpose, templateId, mask(to), status, error, now);
            store.recordResult(tenantId, status, error, now);
        });
        return new Result(status, error);
    }

    static String mask(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }

    private static String cut(String s) {
        return s.length() <= 200 ? s : s.substring(0, 200);
    }
}
