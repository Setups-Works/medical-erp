package com.setupsworks.marunthagam.modules.party.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyDetails;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyTransportRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTransportResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyTransportMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

/** The order of the default-transport rules without a database: setting, options, transporter. */
class PartyTransportServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID TRANSPORTER = UUID.randomUUID();

    private final Party party = new Party(TENANT, new PartyDetails(PartyType.SUPPLIER, null, "S1",
            "Anand Pharma", null, null, null, null, null, null, null, null), null, Instant.EPOCH);
    private final PartyRepository parties = mock(PartyRepository.class);
    private final TransporterDirectory transporters = mock(TransporterDirectory.class);
    private final LookupLists lookups = mock(LookupLists.class);
    private final SettingsFacade settings = mock(SettingsFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final PartyTransportService service = new PartyTransportService(new PartyAccess(parties, permissions), parties,
            Mappers.getMapper(PartyTransportMapper.class), transporters, lookups, settings, audit, Clock.systemUTC());

    private <T> T asTenant(java.util.function.Supplier<T> body) {
        return TenantContext.callAs(TENANT, UUID.randomUUID(), body);
    }

    private void party(UUID current) {
        party.changeTransport(current, null, null, null, Instant.EPOCH);
        when(parties.findForUpdate(TENANT, party.getId())).thenReturn(Optional.of(party));
        when(lookups.contains("transport_mode", "ROAD")).thenReturn(true);
        when(lookups.contains("vehicle_type", "REGULAR")).thenReturn(true);
    }

    private PartyTransportResponse set(UUID transporter, String mode, String vehicle) {
        return service.set(party.getId(), new PartyTransportRequest(transporter, mode, vehicle), 0);
    }

    private String code(Runnable r) {
        try {
            asTenant(() -> {
                r.run();
                return null;
            });
        } catch (MarunthagamException e) {
            return e.code();
        }
        return "";
    }

    @Test
    void offSettingRefusesBeforeAnythingElse() {
        party(null);
        when(settings.flag("party.transport_defaults")).thenReturn(false);
        assertThat(code(() -> set(null, "BOAT", null))).isEqualTo("PARTY_TRANSPORT_DEFAULTS_OFF");
        verify(parties, never()).saveAndFlush(any());
    }

    @Test
    void unknownOptionsAndInactiveTransporterAreRefused() {
        party(null);
        when(settings.flag("party.transport_defaults")).thenReturn(true);
        assertThat(code(() -> set(null, "BOAT", null))).isEqualTo("PARTY_TRANSPORT_MODE_INVALID");
        assertThat(code(() -> set(null, "ROAD", "HUGE"))).isEqualTo("PARTY_VEHICLE_TYPE_INVALID");
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.of(new TransporterRef(TRANSPORTER, "X", false)));
        assertThat(code(() -> set(TRANSPORTER, "ROAD", "REGULAR"))).isEqualTo("PARTY_TRANSPORTER_INVALID");
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.empty());
        assertThat(code(() -> set(TRANSPORTER, null, null))).isEqualTo("PARTY_TRANSPORTER_INVALID");
    }

    @Test
    void anAlreadySavedInactiveTransporterMayStay() {
        party(TRANSPORTER);
        when(settings.flag("party.transport_defaults")).thenReturn(true);
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.of(new TransporterRef(TRANSPORTER, "X", false)));
        asTenant(() -> set(TRANSPORTER, "ROAD", null));
        verify(parties).saveAndFlush(party);
        assertThat(party.getTransportMode()).isEqualTo("ROAD");
    }
}
