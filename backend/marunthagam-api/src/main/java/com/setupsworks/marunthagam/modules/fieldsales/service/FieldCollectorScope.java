package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.payment.api.CollectorScope;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

/**
 * MOB-03: a sales representative collects only from the customers of the salesman linked to their login, at their own
 * branches, dated today or at most {@code meno.fieldsales.late-days} back (the same allowance as a late visit).
 */
@Component
class FieldCollectorScope implements CollectorScope {

    private final FieldAccess access;
    private final FieldSelling selling;
    private final FieldSalesService days;
    private final FieldSalesProperties properties;

    FieldCollectorScope(FieldAccess access, FieldSelling selling, FieldSalesService days, FieldSalesProperties properties) {
        this.access = access;
        this.selling = selling;
        this.days = days;
        this.properties = properties;
    }

    @Override
    public Scope of(UUID tenantId, UUID userId) {
        SalesmanRef me = access.linked();
        if (me == null) {
            return new Scope(List.of(), Set.of(), days.today());
        }
        return new Scope(selling.customersOf(tenantId, me.id()).stream().map(c -> new Customer(c.id(), c.name(), c.phone(), c.route())).toList(),
                access.usableBranches().stream().map(BranchSummary::id).collect(Collectors.toSet()),
                days.today().minusDays(properties.lateDays()));
    }
}
