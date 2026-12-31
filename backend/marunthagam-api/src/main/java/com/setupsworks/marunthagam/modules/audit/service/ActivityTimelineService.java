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
import com.setupsworks.marunthagam.modules.audit.repository.AuditBranchStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Activity timeline (/activity, DSH-07): recent activity of the people in the business, newest first, narrowed by
 * person, area of the product and period. It reads the same append-only trail as the Audit report but shows only
 * the one-line summary: before / after values and addresses stay behind {@code audit.log.view}.
 *
 * <p>An entry carries the branch of the record it is about (since V202612314100); entries about the whole business, and older
 * ones, have none and show only without a branch filter.
 */
@Service
public class ActivityTimelineService {

    public static final String VIEW = "audit.activity.view";

    private final AuditLogStore store;
    private final AuditBranchStore branches;
    private final ObjectProvider<AuditPeople> people;
    private final PermissionChecker permissions;

    ActivityTimelineService(AuditLogStore store, AuditBranchStore branches, ObjectProvider<AuditPeople> people, PermissionChecker permissions) {
        this.store = store;
        this.branches = branches;
        this.people = people;
        this.permissions = permissions;
    }

    public record ActivityChoice(String code, String label) {
    }

    public record ActivityPerson(UUID id, String name) {
    }

    public record ActivityOptions(List<ActivityPerson> people, List<ActivityChoice> modules,
            List<AuditBranchStore.Branch> branches) {
    }

    /** {@code userName} is null for system work (no person). */
    public record ActivityItem(UUID id, Instant at, UUID userId, String userName, String action, String actionLabel,
            String entityType, String entityLabel, String module, String moduleLabel, String summary, String branchName) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record ActivityPage(List<ActivityItem> items, int page, int size, long totalItems, int totalPages) {
    }

    public record Query(UUID userId, ActivityModule module, UUID branchId, Instant from, Instant to, int page, int size) {
    }

    @Transactional(readOnly = true)
    public ActivityOptions options() {
        permissions.require(VIEW);
        List<ActivityPerson> persons = names(TenantContext.requireTenantId()).entrySet().stream()
                .map(e -> new ActivityPerson(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing((ActivityPerson p) -> p.name().toLowerCase(Locale.ROOT)).thenComparing(ActivityPerson::id))
                .toList();
        List<ActivityChoice> modules = Arrays.stream(ActivityModule.values()).map(m -> new ActivityChoice(m.name(), m.label()))
                .toList();
        return new ActivityOptions(persons, modules, branches.branches(TenantContext.requireTenantId()));
    }

    @Transactional(readOnly = true)
    public ActivityPage recent(Query q) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (q.from() != null && q.to() != null && !q.from().isBefore(q.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "AUDIT_RANGE_INVALID",
                    "The start of the period must be before its end.");
        }
        AuditLogStore.Filter filter = new AuditLogStore.Filter(tenantId, q.userId(), null, null, null, q.from(),
                q.to(), q.module() == null ? null : q.module().entityNames(), q.branchId());
        if (q.module() == ActivityModule.OTHER) {
            // "Other" is everything no area claims, which is an exclusion rather than a list.
            filter = new AuditLogStore.Filter(tenantId, q.userId(), null, null, null, q.from(), q.to(), null, q.branchId());
        }
        long total = count(filter, q.module());
        long offset = (long) q.page() * q.size();
        List<AuditLogStore.Row> rows = offset >= total ? List.of() : page(filter, q.module(), (int) offset, q.size());
        Map<UUID, String> names = rows.isEmpty() ? Map.of() : names(tenantId);
        Map<UUID, String> branchNames = rows.isEmpty() ? Map.of() : branches.branches(tenantId).stream()
                .collect(java.util.stream.Collectors.toMap(AuditBranchStore.Branch::id, AuditBranchStore.Branch::name));
        List<ActivityItem> items = rows.stream().map(r -> activity(r, names, branchNames)).toList();
        int totalPages = (int) ((total + q.size() - 1) / q.size());
        return new ActivityPage(items, q.page(), q.size(), total, totalPages);
    }

    private long count(AuditLogStore.Filter f, ActivityModule module) {
        return module == ActivityModule.OTHER ? store.countExcluding(f, ActivityModule.claimedNames())
                : store.count(f);
    }

    private List<AuditLogStore.Row> page(AuditLogStore.Filter f, ActivityModule module, int offset, int limit) {
        return module == ActivityModule.OTHER ? store.pageExcluding(f, ActivityModule.claimedNames(), offset, limit)
                : store.page(f, offset, limit);
    }

    private Map<UUID, String> names(UUID tenantId) {
        AuditPeople directory = people.getIfAvailable();
        return directory == null ? Map.of() : directory.names(tenantId);
    }

    private static ActivityItem activity(AuditLogStore.Row r, Map<UUID, String> names,
            Map<UUID, String> branchNames) {
        ActivityModule module = ActivityModule.of(r.entityType());
        return new ActivityItem(r.id(), r.at(), r.userId(), r.userId() == null ? null : names.get(r.userId()),
                r.action(), actionLabel(r.action()), r.entityType(), entityLabel(r.entityType()), module.name(),
                module.label(), r.summary(), r.branchId() == null ? null : branchNames.get(r.branchId()));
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
