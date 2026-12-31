package com.setupsworks.marunthagam.modules.tenancy.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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
import com.setupsworks.marunthagam.modules.tenancy.repository.CustomFieldStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.CustomFieldStore.Def;
import com.setupsworks.marunthagam.modules.tenancy.repository.CustomFieldStore.Target;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Custom fields on items, parties and documents (/admin/custom-fields, PLT-30). A business defines fields per kind of record: text, number, date or a list of choices, with required / searchable / printable switches. A
 * field's key, target and type never change once made (saved values would stop meaning what they did); it can be switched off, which keeps its values. Values are saved per record: every value is checked against the
 * field's type, a list value must be one of its choices, required fields must be filled, and the values of a posted document are fixed with it. Needs customfield.field.view to read, customfield.value.edit to fill in values and
 * customfield.field.manage to define fields.
 */
@Service
public class CustomFieldService {

    public static final String VIEW = "customfield.field.view";
    public static final String EDIT = "customfield.value.edit";
    public static final String MANAGE = "customfield.field.manage";
    private static final List<String> TYPES = List.of("TEXT", "NUMBER", "DATE", "LIST");
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private static final BigDecimal NUMBER_LIMIT = new BigDecimal("1000000000000000");

    @Schema(name = "CustomFieldTarget")
    public record TargetView(String code, String label) {
    }

    @Schema(name = "CustomFieldOptions")
    public record Options(List<TargetView> targets, List<String> types, int maxChoices, int maxTextLength) {
    }

    @Schema(name = "CustomFieldDef")
    public record DefView(String id, String target, String targetLabel, String key, String label, String type, List<String> options, boolean required, boolean searchable, boolean printable, boolean active, int sortOrder, long version) {
    }

    @Schema(name = "CustomFieldCreate")
    public record Create(UUID id, String target, String key, String label, String type, List<String> options, boolean required, boolean searchable, boolean printable) {
    }

    @Schema(name = "CustomFieldChange")
    public record Change(String label, List<String> options, boolean required, boolean searchable, boolean printable, boolean active, Integer sortOrder) {
    }

    @Schema(name = "CustomFieldValue")
    public record ValueView(String fieldId, String key, String label, String type, List<String> options, boolean required, boolean printable, String value) {
    }

    @Schema(name = "CustomFieldValues")
    public record ValuesView(String target, String recordId, boolean locked, List<ValueView> fields) {
    }

    @Schema(name = "CustomFieldHit")
    public record HitView(String recordId, String value) {
    }

    private final CustomFieldStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    CustomFieldService(CustomFieldStore store, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- definitions

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(store.targets().stream().map(t -> new TargetView(t.code(), t.label())).toList(), TYPES, 50, 500);
    }

    @Transactional(readOnly = true)
    public List<DefView> list(String target, Boolean active) {
        permissions.require(VIEW);
        if (target != null && store.target(target).isEmpty()) {
            throw invalid("target", "That kind of record is not known.");
        }
        return store.defs(TenantContext.requireTenantId(), target, active).stream().map(this::view).toList();
    }

    @Transactional
    public DefView create(Create c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (c.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't make two fields.");
        }
        Def replay = store.find(tenantId, c.id()).orElse(null);
        if (replay != null) {
            return view(replay);
        }
        Target target = c.target() == null ? null : store.target(c.target()).orElse(null);
        if (target == null) {
            throw invalid("target", "Choose where the field goes.");
        }
        String key = c.key() == null ? "" : c.key().trim();
        if (!key.matches("^[a-z][a-z0-9_]{1,29}$")) {
            throw invalid("key", "Use 2 to 30 lower-case letters, digits or underscores, starting with a letter.");
        }
        String label = label(c.label());
        if (c.type() == null || !TYPES.contains(c.type())) {
            throw invalid("type", "Choose text, number, date or list.");
        }
        String options = options(c.type(), c.options());
        if (store.keyTaken(tenantId, target.code(), key)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CUSTOM_FIELD_KEY_TAKEN", "A field with this key already exists for " + target.label().toLowerCase() + ".").setProperty("field", "key");
        }
        if (store.labelTaken(tenantId, target.code(), label, null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CUSTOM_FIELD_LABEL_TAKEN", "A field with this name already exists for " + target.label().toLowerCase() + ".").setProperty("field", "label");
        }
        Def def = new Def(c.id(), target.code(), key, label, c.type(), options, c.required(), c.searchable(), c.printable(), true, store.nextSort(tenantId, target.code()), 0);
        store.insert(tenantId, def, by, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOM_FIELD, def.id().toString(), "Added the " + c.type().toLowerCase() + " field " + label + " on " + target.label().toLowerCase()));
        return view(store.find(tenantId, def.id()).orElseThrow());
    }

    @Transactional
    public DefView change(UUID id, long version, Change c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Def current = store.find(tenantId, id).orElseThrow(this::notFound);
        if (current.version() != version) {
            throw conflict();
        }
        String label = label(c.label());
        String options = options(current.type(), c.options());
        if (store.labelTaken(tenantId, current.target(), label, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CUSTOM_FIELD_LABEL_TAKEN", "A field with this name already exists.").setProperty("field", "label");
        }
        // A choice that has values saved cannot be taken away: those records would hold a value the field no longer offers.
        if ("LIST".equals(current.type()) && store.valueCount(tenantId, id) > 0) {
            List<String> kept = options == null ? List.of() : parse(options);
            for (String used : usedChoices(tenantId, id)) {
                if (!kept.contains(used)) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "CUSTOM_FIELD_CHOICE_IN_USE", "“" + used + "” is already used on a record, so it can't be removed. Switch the field off instead.").setProperty("field", "options");
                }
            }
        }
        Def next = new Def(id, current.target(), current.key(), label, current.type(), options, c.required(), c.searchable(), c.printable(), c.active(), c.sortOrder() == null ? current.sortOrder() : c.sortOrder(), current.version());
        if (next.equals(current)) {
            return view(current);
        }
        if (!store.update(tenantId, next, version, TenantContext.userId().orElseThrow(), clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOM_FIELD, id.toString(), "Changed the field " + label + (current.active() && !c.active() ? " (switched off)" : !current.active() && c.active() ? " (switched on)" : "")));
        return view(store.find(tenantId, id).orElseThrow());
    }

    private List<String> usedChoices(UUID tenantId, UUID fieldId) {
        // Every saved text value of this field; a list field only ever holds its choices.
        return store.search(tenantId, store.find(tenantId, fieldId).orElseThrow(), "", null, null, 5000).stream().map(CustomFieldStore.Hit::text).distinct().toList();
    }

    private String label(String raw) {
        String label = raw == null ? "" : raw.trim();
        if (label.isEmpty() || label.length() > 60) {
            throw invalid("label", "Enter a name of up to 60 characters.");
        }
        return label;
    }

    private String options(String type, List<String> raw) {
        if (!"LIST".equals(type)) {
            if (raw != null && !raw.isEmpty()) {
                throw invalid("options", "Only a list field has choices.");
            }
            return null;
        }
        List<String> cleaned = raw == null ? List.of() : raw.stream().map(o -> o == null ? "" : o.trim()).toList();
        if (cleaned.size() < 2 || cleaned.size() > 50) {
            throw invalid("options", "A list needs 2 to 50 choices.");
        }
        if (cleaned.stream().anyMatch(o -> o.isEmpty() || o.length() > 60)) {
            throw invalid("options", "Each choice must be 1 to 60 characters.");
        }
        if (cleaned.stream().map(String::toLowerCase).distinct().count() != cleaned.size()) {
            throw invalid("options", "Two choices are the same.");
        }
        return json.writeValueAsString(cleaned);
    }

    private List<String> parse(String options) {
        return options == null ? List.of() : json.readValue(options, STRINGS);
    }

    private DefView view(Def d) {
        String targetLabel = store.target(d.target()).map(Target::label).orElse(d.target());
        return new DefView(d.id().toString(), d.target(), targetLabel, d.key(), d.label(), d.type(), d.options() == null ? null : parse(d.options()), d.required(), d.searchable(), d.printable(), d.active(), d.sortOrder(), d.version());
    }

    // ---------------------------------------------------------------- values

    @Transactional(readOnly = true)
    public ValuesView values(String targetCode, UUID recordId, boolean printableOnly) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Target target = target(targetCode);
        recordMustExist(tenantId, target, recordId);
        Map<UUID, CustomFieldStore.Value> saved = store.values(tenantId, recordId).stream().collect(Collectors.toMap(CustomFieldStore.Value::fieldId, Function.identity()));
        List<ValueView> out = new ArrayList<>();
        for (Def d : store.defs(tenantId, target.code(), true)) {
            if (printableOnly && !d.printable()) {
                continue;
            }
            CustomFieldStore.Value v = saved.get(d.id());
            if (printableOnly && v == null) {
                continue;
            }
            out.add(new ValueView(d.id().toString(), d.key(), d.label(), d.type(), d.options() == null ? null : parse(d.options()), d.required(), d.printable(), v == null ? null : text(v)));
        }
        return new ValuesView(target.code(), recordId.toString(), store.recordLocked(tenantId, target, recordId), out);
    }

    /** {@code values} maps a field id to its value; null or blank clears it. Fields not mentioned keep what they have. */
    @Transactional
    public ValuesView save(String targetCode, UUID recordId, Map<UUID, String> values) {
        permissions.require(EDIT);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        Target target = target(targetCode);
        recordMustExist(tenantId, target, recordId);
        if (store.recordLocked(tenantId, target, recordId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CUSTOM_FIELD_LOCKED", "This document is posted, so its extra fields can't change.");
        }
        Map<UUID, Def> defs = store.defs(tenantId, target.code(), true).stream().collect(Collectors.toMap(Def::id, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<UUID, CustomFieldStore.Value> saved = store.values(tenantId, recordId).stream().collect(Collectors.toMap(CustomFieldStore.Value::fieldId, Function.identity()));
        Instant now = clock.instant();
        int changed = 0;
        for (Map.Entry<UUID, String> e : (values == null ? Map.<UUID, String>of() : values).entrySet()) {
            Def d = defs.get(e.getKey());
            if (d == null) {
                throw invalid("values", "One of the fields does not belong here or is switched off.");
            }
            String raw = e.getValue() == null ? "" : e.getValue().trim();
            if (raw.isEmpty()) {
                if (d.required()) {
                    throw invalid(d.key(), d.label() + " is required.");
                }
                if (saved.remove(d.id()) != null) {
                    store.delete(tenantId, d.id(), recordId);
                    changed++;
                }
                continue;
            }
            switch (d.type()) {
                case "NUMBER" -> {
                    BigDecimal n = number(d, raw);
                    store.upsert(tenantId, d.id(), recordId, null, n, null, by, now);
                }
                case "DATE" -> store.upsert(tenantId, d.id(), recordId, null, null, date(d, raw), by, now);
                case "LIST" -> {
                    if (!parse(d.options()).contains(raw)) {
                        throw invalid(d.key(), d.label() + " must be one of the choices.");
                    }
                    store.upsert(tenantId, d.id(), recordId, raw, null, null, by, now);
                }
                default -> {
                    if (raw.length() > 500) {
                        throw invalid(d.key(), d.label() + " can be up to 500 characters.");
                    }
                    store.upsert(tenantId, d.id(), recordId, raw, null, null, by, now);
                }
            }
            changed++;
        }
        // Every required field must hold a value after this save.
        Map<UUID, CustomFieldStore.Value> after = store.values(tenantId, recordId).stream().collect(Collectors.toMap(CustomFieldStore.Value::fieldId, Function.identity()));
        for (Def d : defs.values()) {
            if (d.required() && !after.containsKey(d.id())) {
                throw invalid(d.key(), d.label() + " is required.");
            }
        }
        if (changed > 0) {
            int n = changed;
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOM_FIELD_VALUE, recordId.toString(), "Changed " + n + " custom field value" + (n == 1 ? "" : "s") + " on a " + target.label().toLowerCase().replaceAll("s$", "")));
        }
        return values(targetCode, recordId, false);
    }

    private BigDecimal number(Def d, String raw) {
        try {
            BigDecimal n = new BigDecimal(raw);
            if (n.scale() > 4 || n.abs().compareTo(NUMBER_LIMIT) >= 0) {
                throw new NumberFormatException();
            }
            return n;
        } catch (NumberFormatException e) {
            throw invalid(d.key(), d.label() + " must be a number with up to 4 decimals.");
        }
    }

    private LocalDate date(Def d, String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            throw invalid(d.key(), d.label() + " must be a date (yyyy-mm-dd).");
        }
    }

    private static String text(CustomFieldStore.Value v) {
        return v.text() != null ? v.text() : v.number() != null ? v.number().stripTrailingZeros().toPlainString() : v.date().toString();
    }

    /** Records of this kind whose value for a searchable field matches. */
    @Transactional(readOnly = true)
    public List<HitView> search(UUID fieldId, String q) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Def d = store.find(tenantId, fieldId).orElseThrow(this::notFound);
        if (!d.searchable()) {
            throw invalid("fieldId", "This field is not searchable.");
        }
        String raw = q == null ? "" : q.trim();
        if (raw.isEmpty()) {
            throw invalid("q", "Enter something to look for.");
        }
        List<CustomFieldStore.Hit> hits = switch (d.type()) {
            case "NUMBER" -> store.search(tenantId, d, null, number(d, raw), null, 50);
            case "DATE" -> store.search(tenantId, d, null, null, date(d, raw), 50);
            default -> store.search(tenantId, d, raw, null, null, 50);
        };
        return hits.stream().map(h -> new HitView(h.recordId().toString(), h.text() != null ? h.text() : h.number() != null ? h.number().stripTrailingZeros().toPlainString() : h.date().toString())).toList();
    }

    private Target target(String code) {
        return code == null ? null : store.target(code).orElseThrow(() -> invalid("target", "That kind of record is not known."));
    }

    private void recordMustExist(UUID tenantId, Target target, UUID recordId) {
        if (target == null) {
            throw invalid("target", "Choose the kind of record.");
        }
        if (!store.recordExists(tenantId, target, recordId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CUSTOM_FIELD_RECORD_NOT_FOUND", "We couldn’t find that record.");
        }
    }

    private MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CUSTOM_FIELD_NOT_FOUND", "We couldn’t find that field.");
    }

    private MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CUSTOM_FIELD_INVALID", message).setProperty("field", field);
    }
}
