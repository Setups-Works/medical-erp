package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;
import com.setupsworks.marunthagam.modules.returns.mapper.SalesCreditNoteMapperImpl;
import com.setupsworks.marunthagam.modules.returns.repository.NetTotals;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.Filters;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

/** The list's rules with the repositories faked: validation, summary, paging, money text. */
class SalesCreditNoteServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private static final String MODES = "credit_note_settle_mode";

    private final SalesCreditNoteRepository notes = mock(SalesCreditNoteRepository.class);
    private final NetTotals totals = mock(NetTotals.class);
    private final ReturnPlaceRepository places = mock(ReturnPlaceRepository.class);
    private final ReturnPartyRepository parties = mock(ReturnPartyRepository.class);
    private final LookupLists lookups = mock(LookupLists.class);
    private final ReturnLabelRepository labels = mock(ReturnLabelRepository.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final SalesCreditNoteService service = new SalesCreditNoteService(notes, totals, places, parties,
            lookups, labels, new SalesCreditNoteMapperImpl(), permissions);

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static Filters only(String q, String status, String settle) {
        return new Filters(q, status, null, null, settle, null, null);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    private static SalesCreditNote note(String no, SalesCreditNoteStatus status) {
        ReturnPlace place = mock(ReturnPlace.class);
        when(place.getName()).thenReturn("Main shop");
        NoteTotals sums = mock(NoteTotals.class);
        when(sums.getGrand()).thenReturn(new BigDecimal("112.5"));
        SalesCreditNote note = mock(SalesCreditNote.class);
        when(note.getId()).thenReturn(UUID.randomUUID());
        when(note.getDocNo()).thenReturn(no);
        when(note.getDocDate()).thenReturn(LocalDate.of(2026, 12, 3));
        when(note.getPlace()).thenReturn(place);
        when(note.getPartyName()).thenReturn("Asha");
        when(note.getSettleMode()).thenReturn("REFUND");
        when(note.getStatus()).thenReturn(status);
        when(note.getTotals()).thenReturn(sums);
        when(note.getCreatedAt()).thenReturn(Instant.now());
        return note;
    }

    /** The filter reads {@code found} of {@code all} notes, {@code drafts} of them drafts. */
    private void finds(int page, long all, String net, long drafts, SalesCreditNote... found) {
        when(totals.of(eq(SalesCreditNote.class), any(), eq(SalesCreditNoteStatus.POSTED),
                eq(SalesCreditNoteStatus.DRAFT))).thenReturn(new NetTotals.Totals(all, new BigDecimal(net), drafts));
        when(notes.findAll(any(Specification.class), eq(PageRequest.of(page, 25))))
                .thenReturn(new PageImpl<>(List.of(found), PageRequest.of(page, 25), all));
    }

    @Test
    void badSearchStatusSettlementAndRangeAreRefusedBeforeTheCount() {
        when(lookups.contains(MODES, "REFUND")).thenReturn(true);
        assertCode(() -> asUser(() -> service.list(only(" a ", null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "DONE", null), 0, 25)),
                "RETURNS_CREDIT_NOTE_STATUS_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(only(null, null, "GIFT"), 0, 25)),
                "RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.minusDays(1)), 0,
                25)), "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID", 400);
        verify(totals, never()).of(any(), any(), any(), any());
    }

    @Test
    void anUnknownBranchOrCustomerIsA404() {
        UUID other = UUID.randomUUID();
        when(places.existsByTenantIdAndId(tenant, other)).thenReturn(false);
        when(parties.existsCustomer(tenant, other)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, other, null, null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, other, null, null, null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND", 404);
    }

    @Test
    void summaryCoversTheFilteredSetAndTheActionsAreNotBuilt() {
        when(labels.of(MODES)).thenReturn(Map.of("REFUND", "Refund"));
        SalesCreditNote[] rows = java.util.stream.Stream.generate(() -> note("CN/0001", SalesCreditNoteStatus.POSTED))
                .limit(25).toArray(SalesCreditNote[]::new);
        finds(1, 51, "1234.5", 3, rows);
        var page = asUser(() -> service.list(only("  asha ", "posted", null), 1, 25));
        assertThat(page.totalItems()).isEqualTo(51);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.summary().noteCount()).isEqualTo(51);
        assertThat(page.summary().netTotal()).isEqualTo("1234.5000");
        assertThat(page.summary().draftCount()).isEqualTo(3);
        assertThat(page.items().get(0).net()).isEqualTo("112.5000");
        assertThat(page.items().get(0).settleLabel()).isEqualTo("Refund");
        assertThat(page.actions()).extracting(a -> a.key().name()).containsExactly("NEW_CREDIT_NOTE", "REFUND",
                "ADJUST_OUTSTANDING", "CARRY_FORWARD", "PRINT");
        assertThat(page.actions()).allSatisfy(a -> {
            assertThat(a.available()).isFalse();
            assertThat(a.reason()).isNotBlank();
        });
    }

    @Test
    void aPageBeyondTheEndIsEmptyAndKeepsTheTotal() {
        finds(9, 3, "0", 0);
        var page = asUser(() -> service.list(only(null, null, null), 9, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalItems()).isEqualTo(3);
    }

    @Test
    void aMissingNoteIs404AndDetailHasNoLinksWhenNoneAreNamed() {
        UUID id = UUID.randomUUID();
        when(notes.findByTenantIdAndId(tenant, id)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "RETURNS_CREDIT_NOTE_NOT_FOUND", 404);
        SalesCreditNote draft = note("CN/0002", SalesCreditNoteStatus.DRAFT);
        when(notes.findByTenantIdAndId(tenant, id)).thenReturn(Optional.of(draft));
        var detail = asUser(() -> service.get(id));
        assertThat(detail.salesReturn()).isNull();
        assertThat(detail.invoice()).isNull();
        assertThat(detail.net()).isEqualTo("112.5000");
    }

    @Test
    void optionsComeFromTheListNotTheScreen() {
        when(lookups.options(MODES)).thenReturn(List.of(new LookupItem("REFUND", "Refund")));
        var options = asUser(service::options);
        assertThat(options.statuses()).containsExactly("DRAFT", "POSTED", "CANCELLED");
        assertThat(options.settleModes()).extracting(o -> o.code()).containsExactly("REFUND");
    }
}
