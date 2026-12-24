package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;
import com.setupsworks.marunthagam.modules.tenancy.domain.TenantRows;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantSettingRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Settings home page (/admin, PLT-13): every business setting grouped for the screen, and a partial save.
 *
 * <p>What a setting is called, how it is explained, its group, type, limits and options all come from data
 * ({@code setting_definition}, the {@code setting_group} list and the setting's own option list), so adding a setting
 * is a migration, not a code change. Typing and validation are {@link TenantSettingsService}'s, the same code the
 * onboarding configuration step uses.
 *
 * <p>{@code version} of the whole page is the sum of {@code version + 1} over the tenant's stored setting rows
 * ({@link TenantSettingRepository#settingsVersion}): it rises whenever any setting is first stored or changed, and
 * never otherwise. A save carries the version it was loaded at in {@code If-Match}; if anything changed since, 409.
 * Saving values equal to the current ones changes nothing: no row, no version, no audit entry.
 */
@Service
public class SettingsPageService {

    public static final String VIEW = "tenancy.settings.view";
    public static final String MANAGE = "tenancy.settings.manage";
    static final String GROUP_LIST = "setting_group";

    private final TenantSettingsService typed;
    private final TenantSettingRepository settings;
    private final LookupLists lookups;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SettingsPageService(TenantSettingsService typed, TenantSettingRepository settings, LookupLists lookups,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.typed = typed;
        this.settings = settings;
        this.lookups = lookups;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** One setting as the screen needs it. {@code value} is the tenant's own value or the default, as text. */
    public record SettingItem(String key, String label, String help, String type, String listCode,
            List<LookupItem> options, String defaultValue, Integer min, Integer max, String value, String pattern) {
    }

    public record SettingGroup(String code, String label, List<SettingItem> settings) {
    }

    public record SettingsPage(List<SettingGroup> groups, long version) {
    }

    @Transactional(readOnly = true)
    public SettingsPage get() {
        permissions.require(VIEW);
        return page(TenantContext.requireTenantId());
    }

    @Transactional
    public SettingsPage save(Map<String, String> values, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, ReferenceData.SettingDefinition> defs = typed.requireValid(values);
        if (settings.settingsVersion(tenantId) != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed the settings just now. Reload to see the latest and try again.");
        }
        Map<String, String> current = typed.all();
        Map<String, TenantRows.TenantSetting> rows = settings.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantRows.TenantSetting::getKey, Function.identity()));
        Instant now = clock.instant();
        UUID by = TenantContext.userId().orElse(null);
        Map<String, String> before = new LinkedHashMap<>();
        Map<String, String> after = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getValue().equals(current.get(e.getKey()))) {
                continue; // same as now: nothing to store, so the version and the audit trail stay as they are
            }
            TenantRows.TenantSetting row = rows.getOrDefault(e.getKey(),
                    new TenantRows.TenantSetting(tenantId, e.getKey()));
            row.set(e.getValue(), by, now);
            settings.save(row);
            before.put(e.getKey(), current.get(e.getKey()));
            after.put(e.getKey(), e.getValue());
        }
        if (!after.isEmpty()) {
            settings.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, null, after.size() == 1
                    ? "Changed " + defs.get(after.keySet().iterator().next()).getLabel()
                    : "Changed " + after.size() + " settings").before(before).after(after));
        }
        return page(tenantId);
    }

    private SettingsPage page(UUID tenantId) {
        Map<String, String> values = typed.all();
        Map<String, List<LookupItem>> optionLists = new LinkedHashMap<>();
        Map<String, List<SettingItem>> byGroup = new LinkedHashMap<>();
        typed.definitions().forEach(d -> {
            List<LookupItem> options = d.getListCode() == null ? List.of()
                    : optionLists.computeIfAbsent(d.getListCode(), lookups::options);
            byGroup.computeIfAbsent(d.getGroupCode(), g -> new ArrayList<>())
                    .add(new SettingItem(d.getKey(), d.getLabel(), d.getHelp(), d.getValueType(), d.getListCode(),
                            options, d.getDefaultValue(), d.getMinValue(), d.getMaxValue(), values.get(d.getKey()),
                            d.getPattern()));
        });
        List<SettingGroup> groups = new ArrayList<>();
        for (LookupItem g : lookups.options(GROUP_LIST)) {
            List<SettingItem> items = byGroup.remove(g.code());
            if (items != null) {
                groups.add(new SettingGroup(g.code(), g.label(), items));
            }
        }
        // A setting whose group isn't in the list yet (a migration added it first) still shows, under its code.
        byGroup.forEach((code, items) -> groups.add(new SettingGroup(code, code, items)));
        return new SettingsPage(groups, settings.settingsVersion(tenantId));
    }
}
