package com.setupsworks.marunthagam.modules.party.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.party.repository.PartyTransportStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyTransportStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** The order of the default-transport rules without a database: setting, options, transporter. */
class PartyTransportServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTY = UUID.randomUUID();
    private static final UUID TRANSPORTER = UUID.randomUUID();

    private final PartyTransportStore store = mock(PartyTransportStore.class);
    private final TransporterDirectory transporters = mock(TransporterDirectory.class);
    private final LookupLists lookups = mock(LookupLists.class);
    private final SettingsFacade settings = mock(SettingsFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final PartyTransportService service = new PartyTransportService(store, transporters, lookups, settings,
            permissions, audit, Clock.systemUTC());

    private <T> T asTenant(java.util.function.Supplier<T> body) {
        return TenantContext.callAs(TENANT, UUID.randomUUID(), body);
    }

    private void party(UUID current) {
        when(store.find(TENANT, PARTY)).thenReturn(Optional.of(new Row("SUPPLIER", 0, current, null, null, false)));
        when(lookups.contains("transport_mode", "ROAD")).thenReturn(true);
        when(lookups.contains("vehicle_type", "REGULAR")).thenReturn(true);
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
        assertThat(code(() -> service.set(PARTY, null, "BOAT", null, 0))).isEqualTo("PARTY_TRANSPORT_DEFAULTS_OFF");
        verify(store, never()).set(any(), any(), any(), any(), any(), anyLong(), any(), any());
    }

    @Test
    void unknownOptionsAndInactiveTransporterAreRefused() {
        party(null);
        when(settings.flag("party.transport_defaults")).thenReturn(true);
        assertThat(code(() -> service.set(PARTY, null, "BOAT", null, 0))).isEqualTo("PARTY_TRANSPORT_MODE_INVALID");
        assertThat(code(() -> service.set(PARTY, null, "ROAD", "HUGE", 0))).isEqualTo("PARTY_VEHICLE_TYPE_INVALID");
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.of(new TransporterRef(TRANSPORTER, "X", false)));
        assertThat(code(() -> service.set(PARTY, TRANSPORTER, "ROAD", "REGULAR", 0))).isEqualTo("PARTY_TRANSPORTER_INVALID");
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.empty());
        assertThat(code(() -> service.set(PARTY, TRANSPORTER, null, null, 0))).isEqualTo("PARTY_TRANSPORTER_INVALID");
    }

    @Test
    void anAlreadySavedInactiveTransporterMayStay() {
        party(TRANSPORTER);
        when(settings.flag("party.transport_defaults")).thenReturn(true);
        when(transporters.find(TENANT, TRANSPORTER)).thenReturn(Optional.of(new TransporterRef(TRANSPORTER, "X", false)));
        when(store.set(any(), any(), any(), any(), any(), anyLong(), any(), any())).thenReturn(true);
        asTenant(() -> service.set(PARTY, TRANSPORTER, "ROAD", null, 0));
        verify(store).set(any(), any(), any(), any(), any(), anyLong(), any(), any());
    }
}
