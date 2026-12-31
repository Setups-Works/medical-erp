package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;
import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration;
import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration.Recipient;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyRegistrationRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyCreatedResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationCreatedResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationPageResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyRegistrationMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRegistrationRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRegistrationSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Party self-registration (PTY-33). Staff make a link for a retailer or customer; the party opens it with no account, fills
 * the same details as Add customer (GSTIN, licences, addresses, contacts) and submits once; staff then approve (the party is
 * created through the Add customer path, so every rule of that page applies) or reject it with a reason. Nothing is a party
 * before approval. Only the token's SHA-256 is stored, so the link is shown once. A link works for
 * {@code meno.party.registration.ttl}, can be revoked, and refuses a second submission. This is the staff side; the party's
 * side is {@link PublicPartyRegistrationService}.
 */
@Service
public class PartyRegistrationService {

    private static final String MANAGE = "party.registration.manage";
    private static final List<String> STATUSES = List.of("SENT", "PENDING", "APPROVED", "REJECTED", "REVOKED", "EXPIRED");

    private final PartyRegistrationRepository links;
    private final PartyRegistrationMapper mapper;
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

    PartyRegistrationService(PartyRegistrationRepository links, PartyRegistrationMapper mapper, PartyAddService parties,
            PartyOptionsService optionLists, TenantFacade tenants, EmailSender email, AuditRecorder audit,
            PermissionChecker permissions, PartyRegistrationProperties properties, JsonMapper json,
            PlatformTransactionManager txm, Clock clock) {
        this.links = links;
        this.mapper = mapper;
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

    /** The customer types for a link, and what this person may do here (the page shows its buttons from it). */
    @Transactional(readOnly = true)
    public PartyRegistrationOptionsResponse options() {
        boolean manage = permissions.has(MANAGE);
        return new PartyRegistrationOptionsResponse(optionLists.options().customerTypes(), email.enabled(),
                (int) properties.ttl().toDays(), manage, manage && permissions.has(PartyPermissions.CUSTOMER_CREATE));
    }

    @Transactional(readOnly = true)
    public PartyRegistrationPageResponse list(String status, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !STATUSES.contains(wanted)) {
            throw PartyErrors.invalid("PARTY_REGISTRATION_STATUS_INVALID",
                    "Status must be one of " + String.join(", ", STATUSES) + ".");
        }
        Instant now = clock.instant();
        Page<PartyRegistration> found = links.findAll(PartyRegistrationSpecifications.matching(tenantId, wanted,
                q == null || q.isBlank() ? null : SearchText.tidy(q), now), Paging.at(page, size));
        return new PartyRegistrationPageResponse(found.map(l -> mapper.toSummary(l, l.statusAt(now))).getContent(),
                counts(tenantId, now), page, size, found.getTotalElements(), found.getTotalPages());
    }

    /** Statuses nobody is in are left out. */
    private Map<String, Long> counts(UUID tenantId, Instant now) {
        Map<String, Long> counts = new LinkedHashMap<>();
        links.countByStatus(tenantId, now).forEach(c -> {
            if (c.getTotal() > c.getExpired()) {
                counts.put(c.getStatus(), c.getTotal() - c.getExpired());
            }
            if (c.getExpired() > 0) {
                counts.put(PartyRegistration.EXPIRED, c.getExpired());
            }
        });
        return counts;
    }

    @Transactional(readOnly = true)
    public PartyRegistrationDetailResponse get(UUID id) {
        return detail(links.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(PartyRegistrationService::notFound));
    }

    /**
     * Makes the link. The link itself is returned only here; it is emailed when an address was given and mail is set up,
     * after the row is committed so that a slow mail server holds no transaction open.
     */
    public PartyRegistrationCreatedResponse create(PartyRegistrationRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = text(in.recipientName(), "recipientName", 1, 200, "Enter who the link is for.");
        String mail = blankToNull(in.recipientEmail());
        if (mail != null && (mail.length() > 254 || !mail.matches(PartyFieldRules.EMAIL_PATTERN))) {
            throw PartyErrors.invalid("PARTY_REGISTRATION_EMAIL_INVALID", PartyFieldRules.EMAIL_MESSAGE)
                    .setProperty("field", "recipientEmail");
        }
        String note = blankToNull(in.note()) == null ? null
                : text(in.note(), "note", 1, 300, "Keep the note under 300 characters.");
        Recipient recipient = new Recipient(name, mail, blankToNull(in.kind()), note);
        String token = OneTimeTokens.newToken();
        PartyRegistrationDetailResponse created = tx.execute(s -> save(tenantId, recipient, token));
        String link = properties.linkBase() + token;
        return new PartyRegistrationCreatedResponse(created, link, mail != null && email.enabled()
                && sent(mail, name, tenants.displayName(tenantId).orElse("us"), link));
    }

    private PartyRegistrationDetailResponse save(UUID tenantId, Recipient recipient, String token) {
        if (recipient.kind() != null && optionLists.options().customerTypes().stream()
                .noneMatch(k -> recipient.kind().equals(k.code()))) {
            throw PartyErrors.invalid("PARTY_REGISTRATION_KIND_INVALID", "Choose the customer type from the list.")
                    .setProperty("field", "kind");
        }
        Instant now = clock.instant();
        PartyRegistration link = links.saveAndFlush(new PartyRegistration(tenantId, OneTimeTokens.sha256Hex(token),
                recipient, now.plus(properties.ttl()), TenantContext.userId().orElse(null), now));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_REGISTRATION, link.getId(),
                "Registration link for " + recipient.name()));
        return detail(link);
    }

    private boolean sent(String mail, String name, String business, String link) {
        try {
            email.send(new EmailSender.OutgoingEmail(mail, "Please register with " + business,
                    "Hello " + name + ",\n\n" + business
                            + " would like you to fill in your business details once, so we can add you as a customer."
                            + "\n\nOpen this link: " + link + "\n\nThe link works until " + properties.ttl().toDays()
                            + " days after it was sent and can be used once.")
                    .using("CUSTOMER_REGISTRATION", EmailSender.values("name", name, "business", business,
                            "days", properties.ttl().toDays()), link));
            return true;
        } catch (RuntimeException e) {
            return false; // the link is still shown to the person, who can send it by hand
        }
    }

    @Transactional
    public PartyRegistrationDetailResponse revoke(UUID id, long version) {
        PartyRegistration link = forChange(id, version);
        if (!link.isPending() && !PartyRegistration.SENT.equals(link.getStatus())) {
            throw PartyErrors.conflict("PARTY_REGISTRATION_NOT_OPEN",
                    "This link is already " + link.getStatus().toLowerCase(Locale.ROOT) + ".");
        }
        link.revoke(TenantContext.userId().orElse(null), clock.instant());
        links.saveAndFlush(link);
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.PARTY_REGISTRATION, id,
                "Revoked the registration link for " + link.getRecipientName()));
        return detail(link);
    }

    /** Creates the customer from what the party submitted (the Add customer rules decide) and closes the request. */
    @Transactional
    public PartyRegistrationDetailResponse approve(UUID id, long version) {
        permissions.require(PartyPermissions.CUSTOMER_CREATE); // on top of the one the controller checks
        PartyRegistration link = forChange(id, version);
        requirePending(link, "approved");
        PartyCreatedResponse party = parties.addCustomer(form(link));
        link.approve(party.id(), TenantContext.userId().orElse(null), clock.instant());
        links.saveAndFlush(link);
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.PARTY_REGISTRATION, id,
                "Approved " + link.getSubmittedName() + ": customer " + party.code() + " created"));
        return detail(link);
    }

    @Transactional
    public PartyRegistrationDetailResponse reject(UUID id, String reason, long version) {
        String why = text(reason, "reason", 3, 200, "Give a reason of 3 to 200 characters.");
        PartyRegistration link = forChange(id, version);
        requirePending(link, "rejected");
        link.reject(why, TenantContext.userId().orElse(null), clock.instant());
        links.saveAndFlush(link);
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.PARTY_REGISTRATION, id,
                "Rejected the registration of " + link.getSubmittedName() + ": " + why));
        return detail(link);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
    private PartyRegistration forChange(UUID id, long version) {
        PartyRegistration link = links.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(PartyRegistrationService::notFound);
        if (link.getVersion() != version) {
            throw PartyErrors.conflict();
        }
        return link;
    }

    private void requirePending(PartyRegistration link, String action) {
        if (!link.isPending()) {
            throw PartyErrors.conflict("PARTY_REGISTRATION_NOT_PENDING", "Only a submitted registration can be " + action
                    + ". This one is " + link.getStatus().toLowerCase(Locale.ROOT) + ".");
        }
    }

    private PartyRegistrationDetailResponse detail(PartyRegistration link) {
        return mapper.toDetail(link, link.statusAt(clock.instant()), link.getPayload() == null ? null : form(link));
    }

    private PartyCreateRequest form(PartyRegistration link) {
        return json.readValue(link.getPayload(), PartyCreateRequest.class);
    }

    private static String text(String v, String field, int min, int max, String message) {
        String t = v == null ? "" : v.trim();
        if (t.length() < min || t.length() > max || t.matches(".*\\p{Cntrl}.*")) {
            throw PartyErrors.invalid("PARTY_REGISTRATION_INVALID", message).setProperty("field", field);
        }
        return t;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_REGISTRATION_NOT_FOUND",
                "This registration link doesn't exist.");
    }
}
