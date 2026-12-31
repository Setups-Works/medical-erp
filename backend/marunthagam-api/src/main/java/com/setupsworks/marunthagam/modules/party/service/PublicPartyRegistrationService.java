package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.Locale;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationFormResponse;
import com.setupsworks.marunthagam.modules.party.repository.PartyRegistrationRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * The party's side of a registration link (PTY-33): no account, the token is the key. The link is looked up as the
 * system, because it is what tells which business it belongs to; everything after that runs as the person who made it.
 * Every reason a link doesn't work is the same 404, so a guess learns nothing.
 */
@Service
public class PublicPartyRegistrationService {

    private final PartyRegistrationRepository links;
    private final PartyOptionsService optionLists;
    private final TenantFacade tenants;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    PublicPartyRegistrationService(PartyRegistrationRepository links, PartyOptionsService optionLists,
            TenantFacade tenants, AuditRecorder audit, JsonMapper json, PlatformTransactionManager txm, Clock clock) {
        this.links = links;
        this.optionLists = optionLists;
        this.tenants = tenants;
        this.audit = audit;
        this.json = json;
        this.tx = new TransactionTemplate(txm);
        this.clock = clock;
    }

    public PartyRegistrationFormResponse form(String token) {
        PartyRegistration link = openLink(token);
        return TenantContext.callAs(link.getTenantId(), link.getCreatedBy(), () -> tx.execute(s ->
                new PartyRegistrationFormResponse(tenants.displayName(link.getTenantId()).orElse("this business"),
                        link.getRecipientName(), link.getKind(), link.getExpiresAt(), optionLists.options())));
    }

    /** Keeps the submission for review. One submission per link. */
    public void submit(String token, PartyCreateRequest in) {
        PartyRegistration link = openLink(token);
        PartyCreateRequest body = link.getKind() == null ? in : withKind(in, link.getKind());
        TenantContext.callAs(link.getTenantId(), link.getCreatedBy(), () -> tx.execute(s -> {
            keep(link, body);
            return null;
        }));
    }

    private void keep(PartyRegistration found, PartyCreateRequest body) {
        PartyOptionsResponse options = optionLists.options();
        if (options.customerTypes().stream().noneMatch(k -> body.kind().equals(k.code()))) {
            throw invalid("kind", "Choose the type from the list.");
        }
        if (options.registrationTypes().stream().noneMatch(r -> body.registrationType().equals(r.code()))) {
            throw invalid("registrationType", "Choose the GST registration type from the list.");
        }
        PartyRegistration link = links.findForUpdate(found.getTenantId(), found.getId())
                .filter(l -> l.isOpen(clock.instant())).orElseThrow(PublicPartyRegistrationService::gone);
        String name = body.name().trim();
        String gstin = body.gstin() == null || body.gstin().isBlank() ? null
                : body.gstin().trim().toUpperCase(Locale.ROOT);
        link.submit(json.writeValueAsString(body), name, gstin, clock.instant());
        links.saveAndFlush(link);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PARTY_REGISTRATION, link.getId(),
                name + " submitted their details through the registration link"));
    }

    private PartyRegistration openLink(String token) {
        if (token == null || token.length() < 20 || token.length() > 200) {
            throw gone();
        }
        return TenantContext.callAsSystem(() -> tx.execute(s -> links.findByTokenHash(OneTimeTokens.sha256Hex(token))
                .filter(l -> l.isOpen(clock.instant()) && tenants.isActive(l.getTenantId()))))
                .orElseThrow(PublicPartyRegistrationService::gone);
    }

    private static PartyCreateRequest withKind(PartyCreateRequest in, String kind) {
        return new PartyCreateRequest(in.code(), in.name(), in.printName(), kind, in.registrationType(), in.gstin(),
                in.rateMode(), in.creditDays(), in.creditLimit(), in.contacts(), in.addresses(), in.licences());
    }

    private static MarunthagamException gone() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_REGISTRATION_LINK_INVALID",
                "This link doesn't work any more. Ask for a new one.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return PartyErrors.invalid("PARTY_REGISTRATION_INVALID", message).setProperty("field", field);
    }
}
