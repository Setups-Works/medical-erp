package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.Header;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.Reason;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.Summary;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService.Filters;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The history's rules with the store faked: permission first, validation, summary, paging, money text. */
class SalesReturnServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final SalesReturnStore store = mock(SalesReturnStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final com.setupsworks.marunthagam.modules.returns.repository.ReturnPostStore posted =
            mock(com.setupsworks.marunthagam.modules.returns.repository.ReturnPostStore.class);
    private final com.setupsworks.marunthagam.modules.sales.api.ReturnCredits credits =
            mock(com.setupsworks.marunthagam.modules.sales.api.ReturnCredits.class);
    private final SalesReturnService service = new SalesReturnService(store, permissions, new SalesReturnProperties(200, 20, java.util.Set.of()),
            mock(com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore.class),
            posted, credits, mock(com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade.class),
            mock(ReturnBranches.class));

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

    private static Header header(String no, String status) {
        return new Header(UUID.randomUUID(), UUID.randomUUID(), "Main shop", UUID.randomUUID(), no,
                LocalDate.of(2026, 12, 3), null, "Asha", null, null, null, "WRONG_ITEM", "Wrong item given", null,
                status, new BigDecimal("100"), new BigDecimal("6"), new BigDecimal("6"), BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("0.5"), new BigDecimal("112.5"), null, null, null,
                java.time.Instant.now(), 0, 2, false);
    }

    @Test
    void needsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(SalesReturnService.VIEW);
        assertCode(() -> asUser(() -> service.list(only(null, null, null), 0, 25)), "COMMON_PERMISSION_DENIED", 403);
        assertCode(() -> asUser(() -> service.get(UUID.randomUUID())), "COMMON_PERMISSION_DENIED", 403);
        assertCode(() -> asUser(service::options), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(store);
    }

    @Test
    void badSearchStatusReasonAndRangeAreRefusedBeforeTheCount() {
        when(store.reasons()).thenReturn(List.of(new Reason("WRONG_ITEM", "Wrong item given")));
        assertCode(() -> asUser(() -> service.list(only(" a ", null, null), 0, 25)),
                "RETURNS_SALES_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "DONE", null), 0, 25)),
                "RETURNS_SALES_STATUS_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(only(null, null, "BORED"), 0, 25)),
                "RETURNS_SALES_REASON_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.minusDays(1)), 0,
                25)), "RETURNS_SALES_DATE_RANGE_INVALID", 400);
        verify(store, never()).summary(any(), any());
    }

    @Test
    void anUnknownBranchOrCustomerIsA404() {
        UUID other = UUID.randomUUID();
        when(store.branchExists(tenant, other)).thenReturn(false);
        when(store.customerExists(tenant, other)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, other, null, null, null), 0, 25)),
                "RETURNS_SALES_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, other, null, null, null, null), 0, 25)),
                "RETURNS_SALES_CUSTOMER_NOT_FOUND", 404);
    }

    /** The code is as good as cash, so seeing returns is not enough to see it. */
    @Test
    void theExchangeCodeIsOnlyForSomeoneWhoMayMakeReturns() {
        UUID id = UUID.randomUUID();
        UUID note = UUID.randomUUID();
        when(store.find(tenant, id)).thenReturn(java.util.Optional.of(header("SR/0001", "POSTED")));
        when(posted.exchangeNote(tenant, id)).thenReturn(java.util.Optional.of(note));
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
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(51, new BigDecimal("1234.5"), 3));
        when(store.page(eq(tenant), any(), eq(25), eq(25))).thenReturn(List.of(header("SR/0001", "POSTED")));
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
        var captor = org.mockito.ArgumentCaptor.forClass(SalesReturnStore.Filter.class);
        verify(store).summary(eq(tenant), captor.capture());
        assertThat(captor.getValue().status()).isEqualTo("POSTED");
        assertThat(captor.getValue().pattern()).isEqualTo("%asha%");
    }

    @Test
    void newReturnIsAvailableOnlyWithTheManagePermissionAndExchangeNever() {
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(0, BigDecimal.ZERO, 0));
        when(permissions.has("returns.sales.manage")).thenReturn(true);
        var open = asUser(() -> service.list(only(null, null, null), 0, 25));
        assertThat(open.actions().get(0).available()).isTrue();
        assertThat(open.actions().get(0).reason()).isNull();
        assertThat(open.actions().get(1).available()).isFalse();
    }

    @Test
    void optionsCarryTheLimitsAndTheRestockMarks() {
        when(store.reasons()).thenReturn(List.of(new Reason("DAMAGED", "Damaged")));
        var o = asUser(service::options);
        assertThat(o.restockStates()).containsExactly("SALEABLE", "NOT_SALEABLE", "PENDING");
        assertThat(o.maxLines()).isEqualTo(200);
        assertThat(o.invoiceSearchLimit()).isEqualTo(20);
        assertThat(o.notesMaxLength()).isEqualTo(500);
        assertThat(o.cancelReasonMaxLength()).isEqualTo(200);
    }

    @Test
    void aPageBeyondTheEndIsEmptyWithoutReadingRows() {
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(3, BigDecimal.ZERO, 0));
        var page = asUser(() -> service.list(only(null, null, null), 9, 25));
        assertThat(page.items()).isEmpty();
        assertThat(page.totalItems()).isEqualTo(3);
        verify(store, never()).page(any(), any(), anyInt(), anyInt());
    }

    @Test
    void aMissingReturnIs404() {
        UUID id = UUID.randomUUID();
        when(store.find(tenant, id)).thenReturn(java.util.Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "RETURNS_SALES_RETURN_NOT_FOUND", 404);
    }
}
