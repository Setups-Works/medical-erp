package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.party.repository.PartyTransportStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyTransportStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A supplier's or customer's default transporter, transport mode and vehicle type (PTY-26), for GRN, delivery and
 * e-way bill documents to pre-fill later (none does yet). The mode and vehicle type are options of the platform lists
 * {@code transport_mode} / {@code vehicle_type}; the transporter is the business's own master, read through
 * {@link TransporterDirectory}. The whole feature is the tenant setting {@code party.transport_defaults} (off until
 * the option values are signed off). Reading needs the supplier or customer view permission; a doctor, an unknown id and
 * another business's id are 404. The party's version guards the change. Audited, changed fields only.
 */
@Service
public class PartyTransportService {

    public static final String MANAGE = "party.transport.manage";
    public static final String SETTING = "party.transport_defaults";
    static final String MODES = "transport_mode";
    static final String VEHICLES = "vehicle_type";

    private final PartyTransportStore store;
    private final TransporterDirectory transporters;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTransportService(PartyTransportStore store, TransporterDirectory transporters, LookupLists lookups,
            SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.transporters = transporters;
        this.lookups = lookups;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * {@code enabled}: the tenant setting; when off the values are still shown but cannot be changed.
     * {@code transporterActive} is false when the saved transporter has since been switched off (the default stays and
     * is flagged). The two option lists are what the screen offers.
     */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyTransportDefaults")
    public record TransportDefaults(UUID partyId, boolean enabled, String transporterId, String transporterName,
            Boolean transporterActive, String transportMode, String transportModeLabel, String vehicleType,
            String vehicleTypeLabel, long version, List<LookupItem> transportModes, List<LookupItem> vehicleTypes) {
    }

    @Transactional(readOnly = true)
    public TransportDefaults get(UUID partyId) {
        return view(partyId, load(TenantContext.requireTenantId(), partyId));
    }

    /** A null transporter, mode or vehicle type clears that default. */
    @Transactional
    public TransportDefaults set(UUID partyId, UUID transporterId, String mode, String vehicle, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row before = load(tenantId, partyId);
        if (before.merged()) {
            throw PartyMergeService.merged();
        }
        if (!settings.flag(SETTING)) {
            throw unprocessable("PARTY_TRANSPORT_DEFAULTS_OFF",
                    "Default transport is switched off. Turn it on in Settings first.");
        }
        String chosenMode = blankToNull(mode);
        String chosenVehicle = blankToNull(vehicle);
        if (chosenMode != null && !lookups.contains(MODES, chosenMode)) {
            throw unprocessable("PARTY_TRANSPORT_MODE_INVALID", "Choose a transport mode from the list.");
        }
        if (chosenVehicle != null && !lookups.contains(VEHICLES, chosenVehicle)) {
            throw unprocessable("PARTY_VEHICLE_TYPE_INVALID", "Choose a vehicle type from the list.");
        }
        // Keeping the transporter already saved is fine even if it has since been switched off.
        if (transporterId != null && !transporterId.equals(before.transporterId())) {
            TransporterRef ref = transporters.find(tenantId, transporterId).orElse(null);
            if (ref == null || !ref.active()) {
                throw unprocessable("PARTY_TRANSPORTER_INVALID", "Choose an active transporter from your list.");
            }
        }
        if (!store.set(tenantId, partyId, transporterId, chosenMode, chosenVehicle, version,
                TenantContext.userId().orElse(null), clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Row after = load(tenantId, partyId);
        record(partyId, after, before, after);
        return view(partyId, after);
    }

    private void record(UUID partyId, Row type, Row before, Row after) {
        Map<String, Object> was = new LinkedHashMap<>();
        Map<String, Object> now = new LinkedHashMap<>();
        if (!Objects.equals(before.transporterId(), after.transporterId())) {
            was.put("defaultTransporter", name(before.transporterId()));
            now.put("defaultTransporter", name(after.transporterId()));
        }
        if (!Objects.equals(before.transportMode(), after.transportMode())) {
            was.put("defaultTransportMode", before.transportMode());
            now.put("defaultTransportMode", after.transportMode());
        }
        if (!Objects.equals(before.vehicleType(), after.vehicleType())) {
            was.put("defaultVehicleType", before.vehicleType());
            now.put("defaultVehicleType", after.vehicleType());
        }
        if (now.isEmpty()) {
            return;
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE,
                "SUPPLIER".equals(type.partyType()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, partyId,
                "Changed the default transport").before(was).after(now));
    }

    private String name(UUID transporterId) {
        return transporterId == null ? null
                : transporters.find(TenantContext.requireTenantId(), transporterId).map(TransporterRef::name)
                        .orElse(null);
    }

    private Row load(UUID tenantId, UUID partyId) {
        Row row = store.find(tenantId, partyId).filter(r -> !"DOCTOR".equals(r.partyType()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND",
                        "This supplier or customer doesn't exist."));
        permissions.require("SUPPLIER".equals(row.partyType()) ? SupplierListService.VIEW : CustomerListService.VIEW);
        return row;
    }

    private TransportDefaults view(UUID partyId, Row r) {
        TransporterRef ref = r.transporterId() == null ? null
                : transporters.find(TenantContext.requireTenantId(), r.transporterId()).orElse(null);
        List<LookupItem> modes = lookups.options(MODES);
        List<LookupItem> vehicles = lookups.options(VEHICLES);
        return new TransportDefaults(partyId, settings.flag(SETTING),
                r.transporterId() == null ? null : r.transporterId().toString(), ref == null ? null : ref.name(),
                ref == null ? null : ref.active(), r.transportMode(), label(modes, r.transportMode()),
                r.vehicleType(), label(vehicles, r.vehicleType()), r.version(), modes, vehicles);
    }

    private static String label(List<LookupItem> items, String code) {
        return code == null ? null
                : items.stream().filter(i -> i.code().equals(code)).map(LookupItem::label).findFirst().orElse(code);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
