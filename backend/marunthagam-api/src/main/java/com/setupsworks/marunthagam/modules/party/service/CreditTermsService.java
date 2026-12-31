package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.CreditTerms;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.request.CreditTermsRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditHistoryResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditTermsResponse;
import com.setupsworks.marunthagam.modules.party.mapper.CreditMapper;
import com.setupsworks.marunthagam.modules.party.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A customer's credit limit and credit days (PTY-07): the change path with a reason, and the history of changes. The
 * values themselves are {@code party.credit_limit} / {@code party.credit_days} (set when the customer was added); this
 * only adds the audited, version-guarded edit. Rules (mine, Prakalya to confirm): a reason of 3 to 200 characters is
 * needed for every change, raising or lowering; an empty limit removes the limit (no limit = nothing is checked at
 * billing); limit 0 to the configured maximum with up to 2 decimals; days 0 to 365 (configured); a save that changes
 * nothing is a no-op (no new version, no audit entry); a customer merged into another can't be changed. A supplier,
 * a doctor, an unknown id and another business's id are all 404.
 */
@Service
public class CreditTermsService {

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int HISTORY_MAX = 50;

    private final PartyRepository parties;
    private final CreditMapper mapper;
    private final CreditProperties properties;
    private final AuditRecorder audit;
    private final AuditHistory history;
    private final Clock clock;

    CreditTermsService(PartyRepository parties, CreditMapper mapper, CreditProperties properties, AuditRecorder audit,
            AuditHistory history, Clock clock) {
        this.parties = parties;
        this.mapper = mapper;
        this.properties = properties;
        this.audit = audit;
        this.history = history;
        this.clock = clock;
    }

    @Transactional
    public CreditTermsResponse setTerms(UUID customerId, CreditTermsRequest in, long version) {
        Party customer = parties.findForUpdate(TenantContext.requireTenantId(), customerId).filter(Party::isCustomer)
                .orElseThrow(PartyErrors::customerNotFound);
        if (customer.isMerged()) {
            throw PartyErrors.merged();
        }
        BigDecimal limit = limit(in.creditLimit());
        Integer days = in.creditDays();
        if (days != null && (days < 0 || days > properties.maxDays())) {
            throw PartyErrors.invalid("PARTY_CREDIT_DAYS_INVALID",
                    "Enter credit days from 0 to " + properties.maxDays() + ".");
        }
        String reason = reason(in.reason());
        PartyAccess.requireVersion(customer, version);
        if (same(customer.getCreditLimit(), limit) && Objects.equals(customer.getCreditDays(), days)
                && Objects.equals(customer.getCreditMaxOpenBills(), in.maxOpenBills())
                && Objects.equals(customer.getCreditMaxBillAgeDays(), in.maxBillAgeDays())) {
            return mapper.toTerms(customer);
        }
        Map<String, Object> was = terms(customer);
        customer.changeCredit(new CreditTerms(limit, days, in.maxOpenBills(), in.maxBillAgeDays()),
                TenantContext.userId().orElse(null), clock.instant());
        parties.saveAndFlush(customer);
        Map<String, Object> now = terms(customer);
        now.put("kind", "TERMS_CHANGED");
        now.put("reason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Changed the credit terms of " + customer.getName()).before(was).after(now));
        return mapper.toTerms(customer);
    }

    /** The newest changes of this customer's credit terms and overrides, newest first. */
    @Transactional(readOnly = true)
    public List<CreditHistoryResponse> history(UUID customerId) {
        parties.findCustomer(TenantContext.requireTenantId(), customerId).orElseThrow(PartyErrors::customerNotFound);
        return history.recent(AuditEntity.CUSTOMER_CREDIT, customerId, HISTORY_MAX).stream().map(mapper::toHistory)
                .toList();
    }

    private BigDecimal limit(String text) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) {
            return null;
        }
        if (!MONEY.matcher(raw).matches() || new BigDecimal(raw).compareTo(properties.maxLimit()) > 0) {
            throw PartyErrors.invalid("PARTY_CREDIT_LIMIT_INVALID", "Enter a credit limit from 0 to "
                    + TwoDecimals.text(properties.maxLimit()) + ", with up to 2 decimals, or leave it empty.");
        }
        return new BigDecimal(raw);
    }

    static String reason(String text) {
        String r = text == null ? "" : text.trim();
        if (r.length() < 3 || r.length() > 200 || CONTROL.matcher(r).find()) {
            throw PartyErrors.invalid("PARTY_CREDIT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
        }
        return r;
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static Map<String, Object> terms(Party c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("creditLimit", TwoDecimals.text(c.getCreditLimit()));
        m.put("creditDays", c.getCreditDays());
        m.put("maxOpenBills", c.getCreditMaxOpenBills());
        m.put("maxBillAgeDays", c.getCreditMaxBillAgeDays());
        return m;
    }
}
