package com.setupsworks.marunthagam.modules.audit.service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** {@link AuditHistory}: the newest entries of one record, read through the same RLS-protected table as the report. */
@Service
class AuditHistoryService implements AuditHistory {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };
    private static final int MAX = 100;

    private final AuditLogStore store;
    private final ObjectProvider<AuditPeople> people;
    private final JsonMapper json;

    AuditHistoryService(AuditLogStore store, ObjectProvider<AuditPeople> people, JsonMapper json) {
        this.store = store;
        this.people = people;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Entry> recent(AuditEntity entity, UUID entityId, int limit) {
        UUID tenantId = TenantContext.requireTenantId();
        AuditLogStore.Filter filter = new AuditLogStore.Filter(tenantId, null, null, entity.name(),
                entityId.toString(), null, null);
        List<AuditLogStore.Row> rows = store.page(filter, 0, Math.max(1, Math.min(limit, MAX)));
        AuditPeople directory = people.getIfAvailable();
        Map<UUID, String> names = rows.isEmpty() || directory == null ? Map.of() : directory.names(tenantId);
        return rows.stream().map(r -> new Entry(r.id(), r.at(), r.userId() == null ? null : names.get(r.userId()),
                r.action(), label(r.action()), r.summary(), parse(r.before()), parse(r.after()))).toList();
    }

    private Map<String, Object> parse(String text) {
        return text == null ? null : json.readValue(text, MAP);
    }

    // Entries outlive code: a name no longer in the enum still shows, as itself.
    private static String label(String name) {
        return Arrays.stream(AuditAction.values()).filter(a -> a.name().equals(name)).map(AuditAction::label)
                .findFirst().orElse(name);
    }
}
