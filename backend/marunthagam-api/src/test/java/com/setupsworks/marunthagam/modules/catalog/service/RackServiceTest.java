package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemRack;
import com.setupsworks.marunthagam.modules.catalog.domain.Rack;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.RackItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.mapper.RackMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRackRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.RackRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** Rack rules without a database: tidy values, the branch check, versions, unchanged saves and moving medicines. */
class RackServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T06:00:00Z");

    private final RackRepository racks = mock(RackRepository.class);
    private final ItemRackRepository places = mock(ItemRackRepository.class);
    private final BranchDirectory branches = mock(BranchDirectory.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final RackService service = new RackService(racks, places, branches, Mappers.getMapper(RackMapper.class),
            audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID tenant = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();

    @BeforeEach
    void oneBranchAndSavesGiveTheRackBack() {
        when(branches.branches(tenant)).thenReturn(List.of(new BranchSummary(branch, "Main", "MAIN", true)));
        when(racks.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void valuesAreTidied() {
        var rack = as(() -> service.create(new CreateRackRequest(branch, " a-01 ", "  Front   shelf ", "  ")));
        assertThat(rack.code()).isEqualTo("A-01");
        assertThat(rack.name()).isEqualTo("Front shelf");
        assertThat(rack.note()).isNull();
        assertThat(rack.branchName()).isEqualTo("Main");
        assertThat(as(() -> service.create(new CreateRackRequest(branch, "x/1", "N", " Top   left "))).note())
                .isEqualTo("Top left");
    }

    @Test
    void aBranchOfAnotherTenantIsNotFound() {
        UUID other = UUID.randomUUID();
        assertThatThrownBy(() -> as(() -> service.create(new CreateRackRequest(other, "A1", "Shelf", null))))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.code()).isEqualTo("CATALOG_BRANCH_NOT_FOUND");
                });
        assertCode("CATALOG_BRANCH_NOT_FOUND", () -> service.list(other, null, null, 0, 25));
        verify(racks, never()).saveAndFlush(any());
    }

    @Test
    void aTakenCodeIsAConflictAndWritesNothing() {
        when(racks.codeTaken(eq(tenant), eq(branch), eq("A1"), any())).thenReturn(true);
        assertCode("CATALOG_RACK_CODE_TAKEN", () -> service.create(new CreateRackRequest(branch, "a1", "Shelf", null)));
        verify(racks, never()).saveAndFlush(any());
        verify(audit, never()).record(any());
    }

    @Test
    void staleVersionIsAConflictAndAnUnchangedSaveWritesAndAuditsNothing() {
        Rack rack = stored("A1", true);
        assertCode("COMMON_VERSION_CONFLICT",
                () -> service.update(rack.getId(), new UpdateRackRequest("A1", "Shelf", null, true), 1));
        var same = as(() -> service.update(rack.getId(), new UpdateRackRequest(" a1 ", " Shelf ", "", true), 2));
        assertThat(same.version()).isEqualTo(2);
        verify(racks, never()).saveAndFlush(any());
        verify(audit, never()).record(any());
    }

    @Test
    void aRackThatHoldsMedicinesStaysActive() {
        Rack rack = stored("A1", true);
        var held = mock(ItemRackRepository.Held.class);
        when(held.getRackId()).thenReturn(rack.getId());
        when(held.getTotal()).thenReturn(3L);
        when(places.countByRack(eq(tenant), any())).thenReturn(List.of(held));
        assertCode("CATALOG_RACK_NOT_EMPTY",
                () -> service.update(rack.getId(), new UpdateRackRequest("A1", "Shelf", null, false), 2));
        verify(racks, never()).saveAndFlush(any());
    }

    @Test
    void onlyMedicinesNotYetOnTheRackAreMoved() {
        Rack rack = stored("A1", true);
        Rack other = new Rack(tenant, branch, "B1", "Other", null, true, null, NOW);
        UUID here = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        UUID nowhere = UUID.randomUUID();
        ItemRack moved = new ItemRack(other, elsewhere, null, NOW);
        when(places.countPlaceable(eq(tenant), any())).thenReturn(3L);
        when(places.findForUpdate(eq(tenant), eq(branch), any()))
                .thenReturn(List.of(new ItemRack(rack, here, null, NOW), moved));

        var result = as(() -> service.place(rack.getId(),
                new RackItemsRequest(List.of(here, elsewhere, nowhere, nowhere))));

        assertThat(result.placed()).isEqualTo(2);
        assertThat(moved.getRackId()).isEqualTo(rack.getId());
        verify(places).saveAllAndFlush(anyList());
        verify(audit).record(any());
    }

    @Test
    void anInactiveRackTakesNothing() {
        Rack rack = stored("A1", false);
        assertCode("CATALOG_RACK_INACTIVE",
                () -> service.place(rack.getId(), new RackItemsRequest(List.of(UUID.randomUUID()))));
        verify(places, never()).saveAllAndFlush(any());
    }

    private Rack stored(String code, boolean active) {
        Rack rack = new Rack(tenant, branch, code, "Shelf", null, active, null, NOW);
        ReflectionTestUtils.setField(rack, "version", 2L);
        when(racks.findForUpdate(tenant, rack.getId())).thenReturn(Optional.of(rack));
        return rack;
    }

    private void assertCode(String code, Supplier<?> work) {
        assertThatThrownBy(() -> as(work))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private <T> T as(Supplier<T> work) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), work);
    }
}
