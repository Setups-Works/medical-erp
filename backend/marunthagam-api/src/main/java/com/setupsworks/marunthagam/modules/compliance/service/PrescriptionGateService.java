package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedItem;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ScheduleRule;
import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionGateRules;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionGateRules.Given;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PrescriptionGate} over the catalog's recorded classification and the prescription vault. */
@Service
class PrescriptionGateService implements PrescriptionGate {

    static final String VALIDITY_ON = "compliance.rx_validity_enabled";
    static final String VALIDITY_DAYS = "compliance.rx_validity_days";
    /** Business day = India, as the other "today" rules. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final CatalogFacade catalog;
    private final PrescriptionRepository prescriptions;
    private final SettingsFacade settings;
    private final Clock clock;

    PrescriptionGateService(CatalogFacade catalog, PrescriptionRepository prescriptions, SettingsFacade settings, Clock clock) {
        this.catalog = catalog;
        this.prescriptions = prescriptions;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Decision check(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId, UUID invoiceId) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, ScheduleRule> rules = catalog.scheduleRules().stream()
                .collect(Collectors.toMap(ScheduleRule::code, r -> r, (a, b) -> a));
        List<Requirement> needs = new ArrayList<>();
        List<Requirement> unconfirmed = new ArrayList<>();
        for (UUID itemId : new LinkedHashSet<>(itemIds)) {
            RestrictedItem item = catalog.classifiedItem(itemId).orElse(null);
            if (item == null || !item.restricted()) {
                continue;
            }
            ScheduleRule rule = item.scheduleCode() == null ? null : rules.get(item.scheduleCode());
            Boolean schedule = rule == null ? null : rule.rxRequired();
            Requirement r = new Requirement(item.id(), item.name(), item.scheduleCode());
            if (Boolean.TRUE.equals(item.rxRequired()) || Boolean.TRUE.equals(schedule)) {
                needs.add(r);
            } else if (item.rxRequired() == null && schedule == null) {
                unconfirmed.add(r);
            }
        }
        Integer days = settings.flag(VALIDITY_ON) ? settings.number(VALIDITY_DAYS) : null;
        String problem = null;
        if (!needs.isEmpty()) {
            if (prescriptionId == null) {
                problem = PrescriptionGateRules.REQUIRED;
            } else {
                Given given = prescriptions.findGateFactsByTenantIdAndId(tenantId, prescriptionId)
                        .map(p -> new Given(p.getBranchId(), p.getInvoiceId(), p.getRxDate())).orElse(null);
                problem = PrescriptionGateRules.problem(given, branchId, invoiceId, days, LocalDate.now(clock.withZone(ZONE)));
            }
        }
        return new Decision(!needs.isEmpty(), problem == null, problem,
                problem == null ? null : PrescriptionGateRules.message(problem, days), needs, unconfirmed, days);
    }

    @Override
    @Transactional(readOnly = true)
    public void enforce(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId, UUID invoiceId) {
        Decision d = check(branchId, itemIds, prescriptionId, invoiceId);
        if (!d.satisfied()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, d.problemCode(), d.problem());
        }
    }
}
