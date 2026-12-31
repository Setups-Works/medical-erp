package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionResult;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReturnInspectionRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionPageResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.ReturnInspectionMapperImpl;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnStaffRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

/** The inspection rules with the repositories faked: validation, version, DRAFT only, restock mark. */
class ReturnInspectionServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID lineId = UUID.randomUUID();
    private final SalesReturnLineRepository lines = mock(SalesReturnLineRepository.class);
    private final ReturnPlaceRepository places = mock(ReturnPlaceRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
    private final ReturnInspectionService service = new ReturnInspectionService(lines, places,
            mock(ReturnStaffRepository.class), new ReturnInspectionMapperImpl(), audit, new ReturnInspectionProperties(200), clock);

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    /** A real line, so what the service writes on it is what gets saved. */
    private SalesReturnLine line(SalesReturnStatus returnStatus, long version, ReturnInspectionResult result) {
        SalesReturn goods = mock(SalesReturn.class);
        ReturnPlace place = mock(ReturnPlace.class);
        when(goods.getPlace()).thenReturn(place);
        when(goods.getReturnNo()).thenReturn("SR/0001");
        when(goods.getStatus()).thenReturn(returnStatus);
        SalesReturnLine line = org.springframework.beans.BeanUtils.instantiateClass(SalesReturnLine.class);
        ReflectionTestUtils.setField(line, "id", lineId);
        ReflectionTestUtils.setField(line, "version", version);
        ReflectionTestUtils.setField(line, "salesReturn", goods);
        ReflectionTestUtils.setField(line, "itemName", "Amoxicillin");
        ReflectionTestUtils.setField(line, "qty", new BigDecimal("2"));
        ReflectionTestUtils.setField(line, "restockState", RestockState.PENDING);
        ReflectionTestUtils.setField(line, "inspectionResult", result);
        return line;
    }

    private static ReturnInspectionRequest wants(String result, String note) {
        return new ReturnInspectionRequest(result, note);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    @Test
    void anUnknownLineIs404() {
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.record(lineId, wants("SALEABLE", null), 0)),
                "RETURNS_INSPECTION_LINE_NOT_FOUND", 404);
    }

    @Test
    void aStaleVersionIsRefused() {
        SalesReturnLine line = line(SalesReturnStatus.DRAFT, 3, null);
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line));
        assertCode(() -> asUser(() -> service.record(lineId, wants("SALEABLE", null), 2)),
                "COMMON_VERSION_CONFLICT", 409);
    }

    @Test
    void aPostedReturnCannotBeInspectedAgain() {
        SalesReturnLine line = line(SalesReturnStatus.POSTED, 0, ReturnInspectionResult.SALEABLE);
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line));
        assertCode(() -> asUser(() -> service.record(lineId, wants("DAMAGED", null), 0)),
                "RETURNS_INSPECTION_NOT_DRAFT", 409);
        verify(lines, never()).flush();
        verify(audit, never()).record(any());
    }

    @Test
    void anUnknownResultOrALongNoteIsRefused() {
        SalesReturnLine line = line(SalesReturnStatus.DRAFT, 0, null);
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line));
        assertCode(() -> asUser(() -> service.record(lineId, wants("BROKEN", null), 0)),
                "RETURNS_INSPECTION_RESULT_INVALID", 400);
        assertCode(() -> asUser(() -> service.record(lineId, wants(null, null), 0)),
                "RETURNS_INSPECTION_RESULT_INVALID", 400);
        assertCode(() -> asUser(() -> service.record(lineId, wants("DAMAGED", "x".repeat(201)), 0)),
                "RETURNS_INSPECTION_NOTE_INVALID", 400);
    }

    @Test
    void damagedSetsNotSaleableAndABlankNoteIsStoredAsNothing() {
        SalesReturnLine line = line(SalesReturnStatus.DRAFT, 0, null);
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line));
        ReturnInspectionLineResponse saved = asUser(() -> service.record(lineId, wants("damaged", "   "), 0));
        verify(lines).flush();
        verify(audit).record(any());
        assertThat(line.getInspectionResult()).isEqualTo(ReturnInspectionResult.DAMAGED);
        assertThat(line.getRestockState()).isEqualTo(RestockState.NOT_SALEABLE);
        assertThat(line.getInspectionNote()).isNull();
        assertThat(line.getInspectedBy()).isEqualTo(user);
        assertThat(line.getInspectedAt()).isEqualTo(clock.instant());
        assertThat(saved.canInspect()).isTrue();
    }

    @Test
    void anExpiredResultIsAcceptedWithoutCheckingDates() {
        // The batch is not expired by its date (31 Jan 2027, today is 8 Dec 2026): the pharmacist's word stands.
        SalesReturnLine line = line(SalesReturnStatus.DRAFT, 0, null);
        when(lines.findForUpdate(tenant, lineId)).thenReturn(Optional.of(line));
        asUser(() -> service.record(lineId, wants("EXPIRED", " damp box "), 0));
        assertThat(line.getInspectionResult()).isEqualTo(ReturnInspectionResult.EXPIRED);
        assertThat(line.getRestockState()).isEqualTo(RestockState.NOT_SALEABLE);
        assertThat(line.getInspectionNote()).isEqualTo("damp box");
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
        when(places.existsByTenantIdAndId(tenant, branch)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new ReturnInspectionService.Filters(null, null, branch, null,
                null), 0, 25)), "RETURNS_INSPECTION_BRANCH_NOT_FOUND", 404);
    }

    @Test
    void theCountsOfBothTabsComeWithEveryPage() {
        when(lines.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(i -> new PageImpl<>(List.of(), i.getArgument(1), 3));
        when(lines.count(any(Specification.class))).thenReturn(3L, 2L);
        ReturnInspectionPageResponse pending = asUser(() -> service.list(
                new ReturnInspectionService.Filters(null, null, null, null, null), 0, 2));
        assertThat(pending.totalItems()).isEqualTo(3);
        assertThat(pending.totalPages()).isEqualTo(2);
        assertThat(pending.summary().pending()).isEqualTo(3);
        assertThat(pending.summary().inspected()).isEqualTo(2);
    }
}
