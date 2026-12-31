package com.setupsworks.marunthagam.modules.purchase.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInboxStore;
import com.setupsworks.marunthagam.security.TenantContext;
import jakarta.mail.MessagingException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Takes an email from the mail provider. There is no signed-in person: the secret proves it is the provider, and the
 * private address says whose it is. Each file is kept first and read second, so a bill that can't be drafted is never
 * lost.
 */
@Component
public class PurchaseInboxIntake {

    private final PurchaseInboxService service;
    private final PurchaseInboxStore store;
    private final PurchaseInboxProperties properties;
    private final TransactionTemplate tx;

    PurchaseInboxIntake(PurchaseInboxService service, PurchaseInboxStore store, PurchaseInboxProperties properties,
            PlatformTransactionManager transactions) {
        this.service = service;
        this.store = store;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactions);
    }

    /** @return how many new bills were kept */
    public int receive(String secret, String recipient, byte[] raw) {
        if (!properties.enabled() || secret == null || !MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8), properties.secret().getBytes(StandardCharsets.UTF_8))) {
            throw notFound();
        }
        if (raw.length > properties.maxBytes()) {
            throw new MarunthagamException(HttpStatus.CONTENT_TOO_LARGE, "PURCHASE_INBOX_MAIL_TOO_LARGE",
                    "That email is too large.");
        }
        InboundMail mail;
        try {
            mail = InboundMail.parse(raw, properties.maxFiles());
        } catch (MessagingException | IOException | RuntimeException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INBOX_MAIL_INVALID", "That email can't be read.");
        }
        var owner = owner(recipient, mail.recipients()).orElseThrow(PurchaseInboxIntake::notFound);
        return TenantContext.callAs(owner.tenantId(), owner.runAs(), () -> {
            if (mail.files().isEmpty()) {
                return keep(owner.tenantId(), mail, 0, null, "No CSV or PDF was attached.") == null ? 0 : 1;
            }
            int kept = 0;
            for (int i = 0; i < mail.files().size(); i++) {
                var file = mail.files().get(i);
                UUID id;
                try {
                    id = keep(owner.tenantId(), mail, i, file, null);
                } catch (MarunthagamException e) {
                    id = keep(owner.tenantId(), mail, i, file, e.getMessage());
                    kept += id == null ? 0 : 1;
                    continue;
                }
                if (id != null) {
                    kept++;
                    read(owner.tenantId(), id);
                }
            }
            return kept;
        });
    }

    private UUID keep(UUID tenantId, InboundMail mail, int part, InboundMail.BillFile file, String problem) {
        return tx.execute(s -> service.keep(tenantId, mail, part, file, problem));
    }

    private void read(UUID tenantId, UUID billId) {
        try {
            tx.executeWithoutResult(s -> service.attempt(tenantId, store.bill(tenantId, billId, true).orElseThrow()));
        } catch (MarunthagamException e) {
            tx.executeWithoutResult(s -> service.refused(tenantId, billId, null, null, null, e.getMessage()));
        }
    }

    private java.util.Optional<PurchaseInboxStore.Owner> owner(String recipient, List<String> recipients) {
        Pattern address = Pattern.compile("^" + Pattern.quote(properties.localPrefix().toLowerCase(Locale.ROOT))
                + "([0-9a-f]{32})@" + Pattern.quote(properties.domain().toLowerCase(Locale.ROOT)) + "$");
        return java.util.stream.Stream
                .concat(java.util.stream.Stream.ofNullable(recipient), recipients.stream())
                .map(r -> address.matcher(r.trim().toLowerCase(Locale.ROOT))).filter(Matcher::matches)
                .map(m -> store.owner(m.group(1))).flatMap(java.util.Optional::stream).findFirst();
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_INBOX_NOT_FOUND", "There is no such inbox.");
    }
}
