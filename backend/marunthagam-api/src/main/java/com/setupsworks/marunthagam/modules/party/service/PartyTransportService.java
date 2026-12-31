package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyTransportRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTransportResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyTransportMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final String SETTING = "party.transport_defaults";
    static final String MODES = "transport_mode";
    static final String VEHICLES = "vehicle_type";

    private final PartyAccess access;
    private final PartyRepository parties;
    private final PartyTransportMapper mapper;
    private final TransporterDirectory transporters;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTransportService(PartyAccess access, PartyRepository parties, PartyTransportMapper mapper,
            TransporterDirectory transporters, LookupLists lookups, SettingsFacade settings, AuditRecorder audit,
            Clock clock) {
        this.access = access;
        this.parties = parties;
        this.mapper = mapper;
        this.transporters = transporters;
        this.lookups = lookups;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PartyTransportResponse get(UUID partyId) {
        return response(access.read(partyId));
    }

    /** A null transporter and a blank mode or vehicle type clear that default. */
    @Transactional
    public PartyTransportResponse set(UUID partyId, PartyTransportRequest request, long version) {
        Party party = access.forChange(partyId);
        if (!settings.flag(SETTING)) {
            throw PartyErrors.refused("PARTY_TRANSPORT_DEFAULTS_OFF",
                    "Default transport is switched off. Turn it on in Settings first.");
        }
        String mode = blankToNull(request.transportMode());
        String vehicle = blankToNull(request.vehicleType());
        if (mode != null && !lookups.contains(MODES, mode)) {
            throw PartyErrors.refused("PARTY_TRANSPORT_MODE_INVALID", "Choose a transport mode from the list.");
        }
        if (vehicle != null && !lookups.contains(VEHICLES, vehicle)) {
            throw PartyErrors.refused("PARTY_VEHICLE_TYPE_INVALID", "Choose a vehicle type from the list.");
        }
        // Keeping the transporter already saved is fine even if it has since been switched off.
        UUID transporterId = request.transporterId();
        if (transporterId != null && !transporterId.equals(party.getTransporterId())
                && transporters.find(party.getTenantId(), transporterId).filter(TransporterRef::active).isEmpty()) {
            throw PartyErrors.refused("PARTY_TRANSPORTER_INVALID", "Choose an active transporter from your list.");
        }
        PartyAccess.requireVersion(party, version);
        Map<String, Object> was = new LinkedHashMap<>();
        Map<String, Object> now = new LinkedHashMap<>();
        if (!Objects.equals(party.getTransporterId(), transporterId)) {
            was.put("defaultTransporter", name(party, party.getTransporterId()));
            now.put("defaultTransporter", name(party, transporterId));
        }
        if (!Objects.equals(party.getTransportMode(), mode)) {
            was.put("defaultTransportMode", party.getTransportMode());
            now.put("defaultTransportMode", mode);
        }
        if (!Objects.equals(party.getVehicleType(), vehicle)) {
            was.put("defaultVehicleType", party.getVehicleType());
            now.put("defaultVehicleType", vehicle);
        }
        party.changeTransport(transporterId, mode, vehicle, TenantContext.userId().orElse(null), clock.instant());
        parties.saveAndFlush(party);
        if (!now.isEmpty()) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, PartyAccess.auditEntity(party), partyId,
                    "Changed the default transport").before(was).after(now));
        }
        return response(party);
    }

    private String name(Party party, UUID transporterId) {
        return transporterId == null ? null
                : transporters.find(party.getTenantId(), transporterId).map(TransporterRef::name).orElse(null);
    }

    private PartyTransportResponse response(Party party) {
        TransporterRef transporter = party.getTransporterId() == null ? null
                : transporters.find(party.getTenantId(), party.getTransporterId()).orElse(null);
        List<LookupItem> modes = lookups.options(MODES);
        List<LookupItem> vehicles = lookups.options(VEHICLES);
        return mapper.toResponse(party, transporter, settings.flag(SETTING), label(modes, party.getTransportMode()),
                label(vehicles, party.getVehicleType()), modes, vehicles);
    }

    private static String label(List<LookupItem> items, String code) {
        return code == null ? null
                : items.stream().filter(i -> i.code().equals(code)).map(LookupItem::label).findFirst().orElse(code);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
