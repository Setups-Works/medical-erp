package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyCreatedResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse;
import com.setupsworks.marunthagam.modules.party.repository.PartyRegistrationStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyRegistrationStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Party self-registration (PTY-33). Staff make a link for a retailer or customer; the party opens it with no account, fills
 * the same details as Add customer (GSTIN, licences, addresses, contacts) and submits once; staff then approve (the party is
 * created through the Add customer path, so every rule of that page applies) or reject it with a reason. Nothing is a party
 * before approval. Only the token's SHA-256 is stored, so the link is shown once. A link works for
 * {@code meno.party.registration.ttl}, can be revoked, and refuses a second submission. Staff need
 * party.registration.view / .manage; approving also needs party.customer.create (the Add customer permission).
 */
@Service
public class PartyRegistrationService {

    public static final String VIEW = "party.registration.view";
    public static final String MANAGE = "party.registration.manage";
    static final List<String> STATUSES = List.of("SENT", "PENDING", "APPROVED", "REJECTED", "REVOKED", "EXPIRED");

    @Schema(name = "PartyRegistrationSummary")
    public record Summary(UUID id, String recipientName, String recipientEmail, String kind, String status, Instant expiresAt,
            Instant createdAt, Instant submittedAt, String submittedName, String submittedGstin) {
    }

    @Schema(name = "PartyRegistrationPage")
    public record Page(List<Summary> items, Map<String, Long> counts, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "PartyRegistrationDetail")
    public record Detail(UUID id, String recipientName, String recipientEmail, String kind, String note, String status,
            Instant expiresAt, Instant createdAt, Instant submittedAt, Instant reviewedAt, String rejectReason, UUID partyId,
            PartyCreateRequest submitted, long version) {
    }

    @Schema(name = "PartyRegistrationNew")
    public record NewLink(String recipientName, String recipientEmail, String kind, String note) {
    }

    @Schema(name = "PartyRegistrationCreated")
    public record Created(Detail registration, String link, boolean emailed) {
    }

    @Schema(name = "PartyRegistrationOptions")
    public record Options(List<com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem> kinds, boolean emailAvailable, int ttlDays, boolean canManage,
            boolean canApprove) {
    }

    @Schema(name = "PartyRegistrationPublicForm")
    public record PublicForm(String business, String recipientName, String kind, Instant expiresAt, PartyOptionsResponse options) {
    }

    private final PartyRegistrationStore store;
    private final PartyAddService parties;
    private final PartyOptionsService optionLists;
    private final TenantFacade tenants;
    private final EmailSender email;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final PartyRegistrationProperties properties;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    PartyRegistrationService(PartyRegistrationStore store, PartyAddService parties, PartyOptionsService optionLists,
            TenantFacade tenants, EmailSender email, AuditRecorder audit, PermissionChecker permissions,
            PartyRegistrationProperties properties, JsonMapper json, PlatformTransactionManager txm, Clock clock) {
        this.store = store;
        this.parties = parties;
        this.optionLists = optionLists;
        this.tenants = tenants;
        this.email = email;
        this.audit = audit;
        this.permissions = permissions;
        this.properties = properties;
        this.json = json;
        this.tx = new TransactionTemplate(txm);
        this.clock = clock;
    }

    // ------------------------------------------------------------------ staff: reads

    public Options options() {
        permissions.require(VIEW);
        return tx.execute(s -> new Options(optionLists.options().customerTypes(), email.enabled(),
                (int) properties.ttl().toDays(), permissions.has(MANAGE), permissions.has(MANAGE) && permissions.has(PartyPermissions.CUSTOMER_CREATE)));
    }

    public Page list(String status, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_REGISTRATION_STATUS_INVALID",
                    "Status must be one of " + String.join(", ", STATUSES) + ".");
        }
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        String like = search == null || search.isEmpty() ? null
                : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Instant now = clock.instant();
        return tx.execute(s -> {
            long total = store.count(tenantId, st, like, now);
            long offset = (long) page * size;
            List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, st, like, now, (int) offset, size).stream()
                    .map(r -> summary(r, now)).toList();
            Map<String, Long> counts = new LinkedHashMap<>();
            store.counts(tenantId, now).forEach(c -> counts.put(c[0], Long.parseLong(c[1])));
            return new Page(rows, counts, page, size, total, (int) ((total + size - 1) / size));
        });
    }

    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return tx.execute(s -> detail(find(tenantId, id, false)));
    }

    // ------------------------------------------------------------------ staff: writes

    /** Makes the link. The link itself is returned only here; it is emailed when an address was given and mail is set up. */
    public Created create(NewLink cmd) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        String name = text(cmd.recipientName(), "recipientName", 1, 200, "Enter who the link is for.");
        String mail = cmd.recipientEmail() == null || cmd.recipientEmail().isBlank() ? null : cmd.recipientEmail().trim();
        if (mail != null && (mail.length() > 254 || !mail.matches(PartyFieldRules.EMAIL_PATTERN))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_REGISTRATION_EMAIL_INVALID", PartyFieldRules.EMAIL_MESSAGE).setProperty("field", "recipientEmail");
        }
        String note = cmd.note() == null || cmd.note().isBlank() ? null : text(cmd.note(), "note", 1, 300, "Keep the note under 300 characters.");
        String kind = cmd.kind() == null || cmd.kind().isBlank() ? null : cmd.kind().trim();
        Instant now = clock.instant();
        String token = OneTimeTokens.newToken();
        UUID id = Uuids.v7();
        Detail created = tx.execute(s -> {
            if (kind != null && optionLists.options().customerTypes().stream().noneMatch(k -> kind.equals(k.code()))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_REGISTRATION_KIND_INVALID", "Choose the customer type from the list.")
                        .setProperty("field", "kind");
            }
            store.insert(tenantId, id, OneTimeTokens.sha256Hex(token), name, mail, kind, note, now.plus(properties.ttl()), userId, now);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_REGISTRATION, id, "Registration link for " + name));
            return detail(find(tenantId, id, false));
        });
        String link = properties.linkBase() + token;
        boolean emailed = false;
        if (mail != null && email.enabled()) {
            String business = tenants.displayName(tenantId).orElse("us");
            try {
                email.send(new EmailSender.OutgoingEmail(mail, "Please register with " + business,
                        "Hello " + name + ",\n\n" + business + " would like you to fill in your business details once, so we can add you as a customer."
                                + "\n\nOpen this link: " + link + "\n\nThe link works until " + properties.ttl().toDays() + " days after it was sent and can be used once."));
                emailed = true;
            } catch (RuntimeException e) {
                emailed = false; // the link is still shown to the person, who can send it by hand
            }
        }
        return new Created(created, link, emailed);
    }

    public Detail revoke(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        return tx.execute(s -> {
            Row r = find(tenantId, id, true);
            checkVersion(r, ifMatch);
            if (!r.status().equals("SENT") && !r.status().equals("PENDING")) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_REGISTRATION_NOT_OPEN", "This link is already " + r.status().toLowerCase(Locale.ROOT) + ".");
            }
            if (!store.revoke(tenantId, id, r.version(), userId, clock.instant())) {
                throw conflict();
            }
            audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.PARTY_REGISTRATION, id, "Revoked the registration link for " + r.recipientName()));
            return detail(find(tenantId, id, false));
        });
    }

    /** Creates the customer from what the party submitted (the Add customer rules decide) and closes the request. */
    public Detail approve(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        permissions.require(PartyPermissions.CUSTOMER_CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        return tx.execute(s -> {
            Row r = find(tenantId, id, true);
            checkVersion(r, ifMatch);
            if (!r.status().equals("PENDING")) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_REGISTRATION_NOT_PENDING", "Only a submitted registration can be approved. This one is " + r.status().toLowerCase(Locale.ROOT) + ".");
            }
            PartyCreatedResponse party = parties.addCustomer(read(r));
            if (!store.approve(tenantId, id, r.version(), party.id(), userId, clock.instant())) {
                throw conflict();
            }
            audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.PARTY_REGISTRATION, id, "Approved " + r.submittedName() + ": customer " + party.code() + " created"));
            return detail(find(tenantId, id, false));
        });
    }

    public Detail reject(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        String why = text(reason, "reason", 3, 200, "Give a reason of 3 to 200 characters.");
        return tx.execute(s -> {
            Row r = find(tenantId, id, true);
            checkVersion(r, ifMatch);
            if (!r.status().equals("PENDING")) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_REGISTRATION_NOT_PENDING", "Only a submitted registration can be rejected. This one is " + r.status().toLowerCase(Locale.ROOT) + ".");
            }
            if (!store.reject(tenantId, id, r.version(), why, userId, clock.instant())) {
                throw conflict();
            }
            audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.PARTY_REGISTRATION, id, "Rejected the registration of " + r.submittedName() + ": " + why));
            return detail(find(tenantId, id, false));
        });
    }

    // ------------------------------------------------------------------ the party's side (no account; the token is the key)

    /** What the party's form needs. Every reason a link doesn't work is the same 404, so a guess learns nothing. */
    public PublicForm form(String token) {
        Row link = openLink(token);
        return TenantContext.callAs(link.tenantId(), link.createdBy(), () -> tx.execute(s -> new PublicForm(
                tenants.displayName(link.tenantId()).orElse("this business"), link.recipientName(), link.kind(), link.expiresAt(),
                optionLists.options())));
    }

    /** Keeps the submission for review. One submission per link. */
    public void submit(String token, PartyCreateRequest in) {
        Row link = openLink(token);
        PartyCreateRequest body = link.kind() == null ? in : withKind(in, link.kind());
        TenantContext.callAs(link.tenantId(), link.createdBy(), () -> tx.execute(s -> {
            PartyOptionsResponse o = optionLists.options();
            if (o.customerTypes().stream().noneMatch(k -> body.kind().equals(k.code()))) {
                throw invalid("kind", "Choose the type from the list.");
            }
            if (o.registrationTypes().stream().noneMatch(r -> body.registrationType().equals(r.code()))) {
                throw invalid("registrationType", "Choose the GST registration type from the list.");
            }
            Row locked = store.byTokenHash(OneTimeTokens.sha256Hex(token), true).orElseThrow(PartyRegistrationService::gone);
            String gstin = body.gstin() == null || body.gstin().isBlank() ? null : body.gstin().trim().toUpperCase(Locale.ROOT);
            if (!store.submit(link.tenantId(), locked.id(), write(body), body.name().trim(), gstin, clock.instant())) {
                throw gone();
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PARTY_REGISTRATION, locked.id(),
                    body.name().trim() + " submitted their details through the registration link"));
            return null;
        }));
    }

    // ------------------------------------------------------------------ helpers

    private Row openLink(String token) {
        if (token == null || token.length() < 20 || token.length() > 200) {
            throw gone();
        }
        Row r = TenantContext.callAsSystem(() -> tx.execute(s -> store.byTokenHash(OneTimeTokens.sha256Hex(token), false))).orElseThrow(PartyRegistrationService::gone);
        if (!r.status().equals("SENT") || isExpired(r, clock.instant()) || !TenantContext.callAsSystem(() -> tenants.isActive(r.tenantId()))) {
            throw gone();
        }
        return r;
    }

    private static MarunthagamException gone() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_REGISTRATION_LINK_INVALID", "This link doesn't work any more. Ask for a new one.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_REGISTRATION_INVALID", message).setProperty("field", field);
    }

    private static PartyCreateRequest withKind(PartyCreateRequest in, String kind) {
        return new PartyCreateRequest(in.code(), in.name(), in.printName(), kind, in.registrationType(), in.gstin(), in.rateMode(),
                in.creditDays(), in.creditLimit(), in.contacts(), in.addresses(), in.licences());
    }

    private Row find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_REGISTRATION_NOT_FOUND", "This registration link doesn't exist."));
    }

    private static boolean isExpired(Row r, Instant now) {
        return r.status().equals("SENT") && !r.expiresAt().isAfter(now);
    }

    private static String effective(Row r, Instant now) {
        return isExpired(r, now) ? "EXPIRED" : r.status();
    }

    private static Summary summary(Row r, Instant now) {
        return new Summary(r.id(), r.recipientName(), r.recipientEmail(), r.kind(), effective(r, now), r.expiresAt(), r.createdAt(),
                r.submittedAt(), r.submittedName(), r.submittedGstin());
    }

    private Detail detail(Row r) {
        return new Detail(r.id(), r.recipientName(), r.recipientEmail(), r.kind(), r.note(), effective(r, clock.instant()), r.expiresAt(),
                r.createdAt(), r.submittedAt(), r.reviewedAt(), r.rejectReason(), r.partyId(), r.payload() == null ? null : read(r), r.version());
    }

    private PartyCreateRequest read(Row r) {
        return json.readValue(r.payload(), PartyCreateRequest.class);
    }

    private String write(PartyCreateRequest in) {
        return json.writeValueAsString(in);
    }

    private static String text(String v, String field, int min, int max, String message) {
        String t = v == null ? "" : v.trim();
        if (t.length() < min || t.length() > max || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_REGISTRATION_INVALID", message).setProperty("field", field);
        }
        return t;
    }

    private static void checkVersion(Row r, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != r.version()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
