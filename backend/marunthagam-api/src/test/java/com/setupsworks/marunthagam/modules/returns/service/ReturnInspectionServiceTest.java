package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnInspectionStore;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnInspectionStore.InspectionLine;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The inspection rules with the store faked: permission first, validation, version, DRAFT only, restock mark. */
class ReturnInspectionServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID lineId = UUID.randomUUID();
    private final ReturnInspectionStore store = mock(ReturnInspectionStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
    private final ReturnInspectionService service = new ReturnInspectionService(store, permissions, audit,
            new ReturnInspectionProperties(200), clock);

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private InspectionLine line(String returnStatus, long version, String result) {
        return new InspectionLine(lineId, version, 1, UUID.randomUUID(), "SR/0001", LocalDate.of(2026, 12, 8),
                returnStatus, UUID.randomUUID(), "Main shop", "Asha", "INV/0001", UUID.randomUUID(), "Amoxicillin",
                "AMX-01", LocalDate.of(2027, 1, 31), new BigDecimal("2"), "PENDING", result, null, null, null, null);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    @Test
    void permissionIsCheckedBeforeAnythingElse() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(anyString());
        assertCode(() -> asUser(() -> service.record(lineId, "SALEABLE", null, "\"0\"")),
                "COMMON_PERMISSION_DENIED", 403);
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters(null, null, null, null, null),
                0, 25)), "COMMON_PERMISSION_DENIED", 403);
        verify(store, never()).record(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void anUnknownLineIs404() {
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.record(lineId, "SALEABLE", null, "\"0\"")),
                "RETURNS_INSPECTION_LINE_NOT_FOUND", 404);
    }

    @Test
    void aMissingOrStaleVersionIsRefused() {
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 3, null)));
        assertCode(() -> asUser(() -> service.record(lineId, "SALEABLE", null, null)),
                "COMMON_PRECONDITION_REQUIRED", 428);
        assertCode(() -> asUser(() -> service.record(lineId, "SALEABLE", null, "\"2\"")),
                "COMMON_VERSION_CONFLICT", 409);
    }

    @Test
    void aPostedReturnCannotBeInspectedAgain() {
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line("POSTED", 0, "SALEABLE")));
        assertCode(() -> asUser(() -> service.record(lineId, "DAMAGED", null, "\"0\"")),
                "RETURNS_INSPECTION_NOT_DRAFT", 409);
        verify(store, never()).record(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void anUnknownResultOrALongNoteIsRefused() {
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 0, null)));
        assertCode(() -> asUser(() -> service.record(lineId, "BROKEN", null, "\"0\"")),
                "RETURNS_INSPECTION_RESULT_INVALID", 400);
        assertCode(() -> asUser(() -> service.record(lineId, null, null, "\"0\"")),
                "RETURNS_INSPECTION_RESULT_INVALID", 400);
        assertCode(() -> asUser(() -> service.record(lineId, "DAMAGED", "x".repeat(201), "\"0\"")),
                "RETURNS_INSPECTION_NOTE_INVALID", 400);
    }

    @Test
    void damagedSetsNotSaleableAndABlankNoteIsStoredAsNothing() {
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 0, null)));
        when(store.find(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 1, "DAMAGED")));
        ReturnInspectionService.Line saved = asUser(() -> service.record(lineId, "damaged", "   ", "\"0\""));
        verify(store).record(eq(tenant), eq(lineId), eq("DAMAGED"), eq("NOT_SALEABLE"), eq(null), eq(user), any());
        verify(audit).record(any());
        assertThat(saved.version()).isEqualTo(1);
        assertThat(saved.canInspect()).isTrue();
    }

    @Test
    void anExpiredResultIsAcceptedWithoutCheckingDates() {
        // The batch is not expired by its date (31 Jan 2027, today is 8 Dec 2026): the pharmacist's word stands.
        when(store.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 0, null)));
        when(store.find(tenant, lineId)).thenReturn(Optional.of(line("DRAFT", 1, "EXPIRED")));
        asUser(() -> service.record(lineId, "EXPIRED", " damp box ", "\"0\""));
        verify(store).record(eq(tenant), eq(lineId), eq("EXPIRED"), eq("NOT_SALEABLE"), eq("damp box"), eq(user),
                any());
    }

    @Test
    void listValidatesStatusSearchRangeAndBranch() {
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters("DONE", null, null, null,
                null), 0, 25)), "RETURNS_INSPECTION_STATUS_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters(null, "a", null, null, null),
                0, 25)), "RETURNS_INSPECTION_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters(null, null, null,
                LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 1)), 0, 25)),
                "RETURNS_INSPECTION_DATE_RANGE_INVALID", 400);
        UUID branch = UUID.randomUUID();
        when(store.branchExists(tenant, branch)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters(null, null, branch, null,
                null), 0, 25)), "RETURNS_INSPECTION_BRANCH_NOT_FOUND", 404);
    }

    @Test
    void pendingIsTheDefaultAndTheTotalFollowsTheTab() {
        when(store.counts(eq(tenant), any())).thenReturn(new ReturnInspectionStore.Counts(3, 2));
        ReturnInspectionService.LinePage pending = asUser(() -> service.list(
                new ReturnInspectionService.Filters(null, null, null, null, null), 0, 2));
        assertThat(pending.totalItems()).isEqualTo(3);
        assertThat(pending.totalPages()).isEqualTo(2);
        assertThat(pending.summary().pending()).isEqualTo(3);
        assertThat(pending.summary().inspected()).isEqualTo(2);
        ReturnInspectionService.LinePage all = asUser(() -> service.list(
                new ReturnInspectionService.Filters("all", null, null, null, null), 5, 25));
        assertThat(all.totalItems()).isEqualTo(5);
        assertThat(all.items()).isEmpty();
    }
}
