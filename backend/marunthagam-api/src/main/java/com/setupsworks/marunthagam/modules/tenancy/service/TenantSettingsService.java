package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;
import com.setupsworks.marunthagam.modules.tenancy.domain.TenantRows;
import com.setupsworks.marunthagam.modules.tenancy.repository.LookupOptionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.SettingDefinitionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantSettingRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settings and option lists: the one place that knows how a setting is typed, defaulted and validated. Onboarding's
 * configuration step and the {@link SettingsFacade} both go through here, so a value accepted on save is exactly a
 * value the facade can read.
 */
@Service
public class TenantSettingsService implements SettingsFacade, LookupLists {

    static final String BOOLEAN = "BOOLEAN";
    static final String INTEGER = "INTEGER";
    static final String LIST = "LIST";
    static final String TEXT = "TEXT";

    private final SettingDefinitionRepository definitions;
    private final TenantSettingRepository settings;
    private final LookupOptionRepository options;

    TenantSettingsService(SettingDefinitionRepository definitions, TenantSettingRepository settings,
            LookupOptionRepository options) {
        this.definitions = definitions;
        this.settings = settings;
        this.options = options;
    }

    // ---------------------------------------------------------------- SettingsFacade

    @Override
    @Transactional(readOnly = true)
    public boolean flag(String key) {
        return Boolean.parseBoolean(read(key, BOOLEAN));
    }

    @Override
    @Transactional(readOnly = true)
    public int number(String key) {
        return Integer.parseInt(read(key, INTEGER));
    }

    @Override
    @Transactional(readOnly = true)
    public String option(String key) {
        return read(key, LIST);
    }

    @Override
    @Transactional(readOnly = true)
    public String text(String key) {
        return read(key, TEXT);
    }

    /** Every setting of the current tenant (its value or the default), in definition order. */
    @Transactional(readOnly = true)
    public Map<String, String> all() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, String> values = new LinkedHashMap<>();
        definitions.findAllByOrderBySortOrderAsc().forEach(d -> values.put(d.getKey(), d.getDefaultValue()));
        settings.findByTenantId(tenantId).forEach(s -> values.put(s.getKey(), s.getValue()));
        return values;
    }

    /** Every definition, in display order (the Settings page reads label, group and help from them). */
    @Transactional(readOnly = true)
    public List<ReferenceData.SettingDefinition> definitions() {
        return definitions.findAllByOrderBySortOrderAsc();
    }

    /** Whether {@code value} fits the definition: type, min / max, or an active option of its list. */
    public boolean isValid(ReferenceData.SettingDefinition def, String value) {
        if (value == null) {
            return false;
        }
        return switch (def.getValueType()) {
            case BOOLEAN -> value.equals("true") || value.equals("false");
            case INTEGER -> {
                try {
                    int v = Integer.parseInt(value);
                    yield (def.getMinValue() == null || v >= def.getMinValue())
                            && (def.getMaxValue() == null || v <= def.getMaxValue());
                } catch (NumberFormatException e) {
                    yield false;
                }
            }
            case LIST -> contains(def.getListCode(), value);
            // Empty is allowed (that part of the bill is left out); no line breaks beyond \n, no control characters.
            case TEXT -> value.length() <= def.getMaxValue() && value.equals(value.strip())
                    && value.chars().noneMatch(c -> Character.isISOControl(c) && c != '\n')
                    && (value.isEmpty() || def.getPattern() == null || value.matches(def.getPattern()));
            default -> false;
        };
    }

    /**
     * The one validation path for every way a setting is saved (onboarding's configuration step and the Settings
     * page): each key must be defined (400 TENANCY_SETTING_UNKNOWN) and each value must fit it (400
     * TENANCY_SETTING_INVALID); {@code field} in the problem is the key. Returns the definitions by key, in order.
     */
    @Transactional(readOnly = true)
    public Map<String, ReferenceData.SettingDefinition> requireValid(Map<String, String> input) {
        Map<String, ReferenceData.SettingDefinition> defs = new LinkedHashMap<>();
        definitions.findAllByOrderBySortOrderAsc().forEach(d -> defs.put(d.getKey(), d));
        for (Map.Entry<String, String> e : input.entrySet()) {
            ReferenceData.SettingDefinition def = defs.get(e.getKey());
            if (def == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_SETTING_UNKNOWN",
                        "Unknown setting " + e.getKey() + ".").setProperty("field", e.getKey());
            }
            if (!isValid(def, e.getValue())) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_SETTING_INVALID",
                        "Invalid value for " + def.getLabel() + ".").setProperty("field", e.getKey());
            }
        }
        return defs;
    }

    private String read(String key, String expectedType) {
        ReferenceData.SettingDefinition def = definitions.findById(key)
                .orElseThrow(() -> new IllegalArgumentException("Unknown setting " + key));
        if (!def.getValueType().equals(expectedType)) {
            throw new IllegalArgumentException(
                    "Setting " + key + " is " + def.getValueType() + ", read as " + expectedType);
        }
        UUID tenantId = TenantContext.requireTenantId();
        String stored = settings.findById(new TenantRows.TenantKey(tenantId, key))
                .map(TenantRows.TenantSetting::getValue).orElse(null);
        if (stored == null) {
            return def.getDefaultValue();
        }
        // Saved values were validated on save; a value that no longer fits (a definition changed since) must not
        // drive stock or money decisions quietly.
        if (!isValid(def, stored)) {
            throw new IllegalStateException("Stored value of setting " + key + " no longer fits its definition");
        }
        return stored;
    }

    // ---------------------------------------------------------------- LookupLists

    @Override
    @Transactional(readOnly = true)
    public List<LookupItem> options(String listCode) {
        return options.findByListCodeAndActiveTrueOrderBySortOrderAsc(listCode).stream()
                .map(o -> new LookupItem(o.getCode(), o.getLabel())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean contains(String listCode, String code) {
        return listCode != null && code != null && options.existsByListCodeAndCodeAndActiveTrue(listCode, code);
    }
}
