package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.api.RestrictedSaleAlerts;
import com.setupsworks.marunthagam.modules.compliance.service.RestrictedAlertService.RestrictedAlertRow;

import org.springframework.stereotype.Service;

/** The billing-facing view of {@link RestrictedAlertService#alertsFor}: same rules, plain API types. */
@Service
class RestrictedSaleAlertsService implements RestrictedSaleAlerts {

    private final RestrictedAlertService alerts;

    RestrictedSaleAlertsService(RestrictedAlertService alerts) {
        this.alerts = alerts;
    }

    @Override
    public List<Alert> forItems(Collection<UUID> itemIds) {
        return alerts.alertsFor(itemIds).stream().map(RestrictedSaleAlertsService::map).toList();
    }

    private static Alert map(RestrictedAlertRow r) {
        return new Alert(r.itemId(), r.name(), r.restricted(), r.scheduleCode(),
                r.warnings().stream()
                        .map(w -> new Step(w.key(), Status.valueOf(w.status()), w.years(), w.text())).toList(),
                r.banned() == null ? null : new BannedMatch(r.banned().kind(), r.banned().title(),
                        r.banned().batchNo(), r.banned().referenceNo(), r.banned().entryCount()),
                r.ceiling() == null ? null : new Ceiling(r.ceiling().ceilingPrice(), r.ceiling().validFrom(),
                        r.ceiling().validTo(), r.ceiling().notificationNo()));
    }
}
