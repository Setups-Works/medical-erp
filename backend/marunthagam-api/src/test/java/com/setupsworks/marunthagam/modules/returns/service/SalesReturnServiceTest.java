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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService.Filters;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.mapper.SalesReturnMapperImpl;
import com.setupsworks.marunthagam.modules.returns.repository.NetTotals;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

/** The history's rules with the repositories faked: validation, summary, paging, money text. */
class SalesReturnServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private static final String REASONS = "sales_return_reason";

    private final SalesReturnRepository returns = mock(SalesReturnRepository.class);
    private final SalesReturnLineRepository lines = mock(SalesReturnLineRepository.class);
    private final SalesCreditNoteRepository notes = mock(SalesCreditNoteRepository.class);
    private final NetTotals totals = mock(NetTotals.class);
    private final ReturnPlaceRepository places = mock(ReturnPlaceRepository.class);
    private final ReturnPartyRepository parties = mock(ReturnPartyRepository.class);
    private final LookupLists lookups = mock(LookupLists.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final com.setupsworks.marunthagam.modules.sales.api.ReturnCredits credits =
            mock(com.setupsworks.marunthagam.modules.sales.api.ReturnCredits.class);
    private final SalesReturnService service = new SalesReturnService(returns, lines, notes, totals, places, parties,
            lookups, mock(ReturnLabelRepository.class), new SalesReturnMapperImpl(),
            new SalesReturnProperties(200, 20, java.util.Set.of()), credits,
            mock(com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade.class), mock(ReturnBranches.class),
            permissions);

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, user, work);
    }

    private static Filters only(String q, String status, String reason) {
        return new Filters(q, status, null, null, reason, null, null);
    }

    private static void assertCode(Supplier<?> call, String code, int httpStatus) {
        assertThatThrownBy(call::get).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.status().value()).isEqualTo(httpStatus);
        });
    }

    private SalesReturn goods(String no, SalesReturnStatus status) {
        ReturnPlace place = mock(ReturnPlace.class);
        NoteTotals sums = mock(NoteTotals.class);
        when(sums.getGrand()).thenReturn(new BigDecimal("112.5"));
        SalesReturn goods = mock(SalesReturn.class);
        when(goods.getId()).thenReturn(UUID.randomUUID());
        when(goods.getTenantId()).thenReturn(tenant);
        when(goods.getPlace()).thenReturn(place);
        when(goods.getReturnNo()).thenReturn(no);
        when(goods.getPartyName()).thenReturn("Asha");
        when(goods.getReasonCode()).thenReturn("WRONG_ITEM");
        when(goods.getStatus()).thenReturn(status);
        when(goods.getTotals()).thenReturn(sums);
        return goods;
    }

    /** The filter reads {@code found} of {@code all} returns, {@code drafts} of them drafts. */
    private void finds(int page, long all, String net, long drafts, SalesReturn... found) {
        when(totals.of(eq(SalesReturn.class), any(), eq(SalesReturnStatus.POSTED), eq(SalesReturnStatus.DRAFT)))
                .thenReturn(new NetTotals.Totals(all, new BigDecimal(net), drafts));
        when(returns.findAll(any(Specification.class), eq(PageRequest.of(page, 25))))
                .thenReturn(new PageImpl<>(List.of(found), PageRequest.of(page, 25), all));
    }

    @Test
    void badSearchStatusReasonAndRangeAreRefusedBeforeTheCount() {
        when(lookups.contains(REASONS, "WRONG_ITEM")).thenReturn(true);
        assertCode(() -> asUser(() -> service.list(only(" a ", null, null), 0, 25)),
                "RETURNS_SALES_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "DONE", null), 0, 25)),
                "RETURNS_SALES_STATUS_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(only(null, null, "BORED"), 0, 25)),
                "RETURNS_SALES_REASON_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.minusDays(1)), 0,
                25)), "RETURNS_SALES_DATE_RANGE_INVALID", 400);
        verify(totals, never()).of(any(), any(), any(), any());
    }

    @Test
    void anUnknownBranchOrCustomerIsA404() {
        UUID other = UUID.randomUUID();
        when(places.existsByTenantIdAndId(tenant, other)).thenReturn(false);
        when(parties.existsCustomer(tenant, other)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, other, null, null, null), 0, 25)),
                "RETURNS_SALES_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, other, null, null, null, null), 0, 25)),
                "RETURNS_SALES_CUSTOMER_NOT_FOUND", 404);
    }

    /** The code is as good as cash, so seeing returns is not enough to see it. */
    @Test
    void theExchangeCodeIsOnlyForSomeoneWhoMayMakeReturns() {
        SalesReturn posted = goods("SR/0001", SalesReturnStatus.POSTED);
        UUID id = posted.getId();
        UUID note = UUID.randomUUID();
        when(returns.findByTenantIdAndId(tenant, id)).thenReturn(Optional.of(posted));
        when(notes.findExchange(tenant, id)).thenReturn(Optional.of(note));
        when(credits.ofCreditNote(tenant, note)).thenReturn(java.util.Optional.of(
                new com.setupsworks.marunthagam.modules.sales.api.ReturnCredits.Credit(UUID.randomUUID(), "AAAA-BBBB-CCCC", "CCCC",
                        new BigDecimal("224"), new BigDecimal("124"), java.time.LocalDate.of(2027, 12, 30))));
        var seen = asUser(() -> service.get(id)).exchange();
        assertThat(seen.code()).isNull();
        assertThat(seen.last4()).isEqualTo("CCCC");
        assertThat(seen.balance()).isEqualTo("124.0000");
        when(permissions.has(SalesReturnService.MANAGE)).thenReturn(true);
        assertThat(asUser(() -> service.get(id)).exchange().code()).isEqualTo("AAAA-BBBB-CCCC");
    }

    @Test
    void summaryCoversTheFilteredSetAndTheActionsNeedTheirPermissions() {
        SalesReturn[] rows = java.util.stream.Stream.generate(() -> goods("SR/0001", SalesReturnStatus.POSTED))
                .limit(25).toArray(SalesReturn[]::new);
        finds(1, 51, "1234.5", 3, rows);
        var page = asUser(() -> service.list(only("  asha ", "posted", null), 1, 25));
        assertThat(page.totalItems()).isEqualTo(51);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.summary().returnCount()).isEqualTo(51);
        assertThat(page.summary().netTotal()).isEqualTo("1234.5000");
        assertThat(page.summary().draftCount()).isEqualTo(3);
        assertThat(page.items().get(0).net()).isEqualTo("112.5000");
        assertThat(page.items().get(0).customerName()).isEqualTo("Asha");
        assertThat(page.actions()).extracting(a -> a.key().name()).containsExactly("NEW_RETURN", "EXCHANGE");
        assertThat(page.actions()).allSatisfy(a -> {
            assertThat(a.available()).isFalse();
            assertThat(a.reason()).isNotBlank();
        });
    }

    @Test
    void newReturnIsAvailableOnlyWithTheManagePermissionAndExchangeNever() {
        finds(0, 0, "0", 0);
        when(permissions.has("returns.sales.manage")).thenReturn(true);
        var open = asUser(() -> service.list(only(null, null, null), 0, 25));
        assertThat(open.actions().get(0).available()).isTrue();
        assertThat(open.actions().get(0).reason()).isNull();
        assertThat(open.actions().get(1).available()).isFalse();
    }

    @Test
    void optionsCarryTheLimitsAndTheRestockMarks() {
        when(lookups.options(REASONS)).thenReturn(List.of(new LookupItem("DAMAGED", "Damaged")));
        var o = asUser(service::options);
        assertThat(o.reasons()).extracting(r -> r.code()).containsExactly("DAMAGED");
        assertThat(o.restockStates()).containsExactly("SALEABLE", "NOT_SALEABLE", "PENDING");
        assertThat(o.maxLines()).isEqualTo(200);
        assertThat(o.invoiceSearchLimit()).isEqualTo(20);
        assertThat(o.notesMaxLength()).isEqualTo(500);
        assertThat(o.cancelReasonMaxLength()).isEqualTo(200);
    }

    @Test
    void aPageBeyondTheEndIsEmptyAndKeepsTheTotal() {
        finds(9, 3, "0", 0);
        var page = asUser(() -> service.list(only(null, null, null), 9, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalItems()).isEqualTo(3);
    }

    @Test
    void aMissingReturnIs404() {
        UUID id = UUID.randomUUID();
        when(returns.findByTenantIdAndId(tenant, id)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "RETURNS_SALES_RETURN_NOT_FOUND", 404);
    }
}
