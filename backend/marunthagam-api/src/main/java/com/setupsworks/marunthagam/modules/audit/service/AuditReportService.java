package com.setupsworks.marunthagam.modules.audit.service;

import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Audit report (/reports/audit, PLT-12): who changed what and when, newest first, filtered by person, kind of
 * record, one record, action and time. Read-only; needs {@code audit.log.view}. Tenant from the token only.
 */
@Service
public class AuditReportService {

    public static final String VIEW = "audit.log.view";
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };

    private final AuditLogStore store;
    private final ObjectProvider<AuditPeople> people;
    private final PermissionChecker permissions;
    private final JsonMapper json;

    AuditReportService(AuditLogStore store, ObjectProvider<AuditPeople> people, PermissionChecker permissions,
            JsonMapper json) {
        this.store = store;
        this.people = people;
        this.permissions = permissions;
        this.json = json;
    }

    public record AuditChoice(String code, String label) {
    }

    public record AuditPerson(UUID id, String name) {
    }

    /**
     * The filter lists: everyone in the tenant, every kind of record and action that can appear, and the areas of the
     * product ({@link ActivityModule}) that group the kinds of record.
     */
    public record AuditOptions(List<AuditPerson> people, List<AuditChoice> entityTypes, List<AuditChoice> actions,
            List<AuditChoice> modules) {
    }

    /**
     * One entry. {@code userName} is null for system work (no person) and "Unknown person" never appears: a person is
     * deactivated, never deleted. {@code before} / {@code after} are already masked.
     */
    public record AuditEntry(UUID id, Instant at, UUID userId, String userName, String action, String actionLabel,
            String entityType, String entityLabel, String module, String moduleLabel, String entityId, String summary,
            Map<String, Object> before, Map<String, Object> after, String ip) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record AuditEntryPage(List<AuditEntry> items, int page, int size, long totalItems, int totalPages) {
    }

    public record Query(UUID userId, AuditAction action, AuditEntity entityType, String entityId, Instant from,
            Instant to, ActivityModule module, int page, int size) {
    }

    @Transactional(readOnly = true)
    public AuditOptions options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<AuditPerson> persons = names(tenantId).entrySet().stream()
                .map(e -> new AuditPerson(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing((AuditPerson p) -> p.name().toLowerCase(Locale.ROOT))
                        .thenComparing(AuditPerson::id))
                .toList();
        List<AuditChoice> entities = Arrays.stream(AuditEntity.values()).map(e -> new AuditChoice(e.name(), e.label()))
                .sorted(Comparator.comparing(AuditChoice::label)).toList();
        List<AuditChoice> actions = Arrays.stream(AuditAction.values()).map(a -> new AuditChoice(a.name(), a.label()))
                .sorted(Comparator.comparing(AuditChoice::label)).toList();
        List<AuditChoice> modules = Arrays.stream(ActivityModule.values())
                .map(m -> new AuditChoice(m.name(), m.label())).toList();
        return new AuditOptions(persons, entities, actions, modules);
    }

    @Transactional(readOnly = true)
    public AuditEntryPage search(Query q) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (q.from() != null && q.to() != null && !q.from().isBefore(q.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "AUDIT_RANGE_INVALID",
                    "The start of the period must be before its end.");
        }
        AuditLogStore.Filter filter = new AuditLogStore.Filter(tenantId, q.userId(),
                q.action() == null ? null : q.action().name(), q.entityType() == null ? null : q.entityType().name(),
                q.entityId(), q.from(), q.to(),
                q.module() == null || q.module() == ActivityModule.OTHER ? null : q.module().entityNames());
        // "Other" is everything no area claims, which is an exclusion rather than a list.
        boolean other = q.module() == ActivityModule.OTHER;
        long total = other ? store.countExcluding(filter, ActivityModule.claimedNames()) : store.count(filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) q.page() * q.size();
        List<AuditLogStore.Row> rows = offset >= total ? List.of()
                : other ? store.pageExcluding(filter, ActivityModule.claimedNames(), (int) offset, q.size())
                        : store.page(filter, (int) offset, q.size());
        Map<UUID, String> names = rows.isEmpty() ? Map.of() : names(tenantId);
        List<AuditEntry> items = rows.stream().map(r -> entry(r, names)).toList();
        int totalPages = (int) ((total + q.size() - 1) / q.size());
        return new AuditEntryPage(items, q.page(), q.size(), total, totalPages);
    }

    private Map<UUID, String> names(UUID tenantId) {
        AuditPeople directory = people.getIfAvailable();
        return directory == null ? Map.of() : directory.names(tenantId);
    }

    private AuditEntry entry(AuditLogStore.Row r, Map<UUID, String> names) {
        ActivityModule module = ActivityModule.of(r.entityType());
        return new AuditEntry(r.id(), r.at(), r.userId(), r.userId() == null ? null : names.get(r.userId()),
                r.action(), actionLabel(r.action()), r.entityType(), entityLabel(r.entityType()), module.name(),
                module.label(), r.entityId(), r.summary(), parse(r.before()), parse(r.after()), r.ip());
    }

    private Map<String, Object> parse(String text) {
        return text == null ? null : json.readValue(text, MAP);
    }

    // Entries outlive code: a name no longer in the enum still shows, as itself.
    private static String actionLabel(String name) {
        return Arrays.stream(AuditAction.values()).filter(a -> a.name().equals(name)).map(AuditAction::label)
                .findFirst().orElse(name);
    }

    private static String entityLabel(String name) {
        return Arrays.stream(AuditEntity.values()).filter(e -> e.name().equals(name)).map(AuditEntity::label)
                .findFirst().orElse(name);
    }
}
