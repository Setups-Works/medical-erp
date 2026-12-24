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
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore.Header;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore.SettleOption;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore.Summary;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.Filters;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The list's rules with the store faked: permission first, validation, summary, paging, money text. */
class SalesCreditNoteServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final SalesCreditNoteStore store = mock(SalesCreditNoteStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final SalesCreditNoteService service = new SalesCreditNoteService(store, permissions);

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

    private static Header header(String no, String status) {
        return new Header(UUID.randomUUID(), UUID.randomUUID(), "Main shop", UUID.randomUUID(), no,
                LocalDate.of(2026, 12, 3), null, "Asha", null, null, null, null, null, null, null, "REFUND",
                "Refund", null, status, new BigDecimal("100"), new BigDecimal("6"), new BigDecimal("6"),
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("0.5"), new BigDecimal("112.5"), null, null, null,
                Instant.now(), 0);
    }

    @Test
    void needsThePermissionAndTouchesNothingWithout() {
        doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require(SalesCreditNoteService.VIEW);
        assertCode(() -> asUser(() -> service.list(only(null, null, null), 0, 25)), "COMMON_PERMISSION_DENIED", 403);
        assertCode(() -> asUser(() -> service.get(UUID.randomUUID())), "COMMON_PERMISSION_DENIED", 403);
        assertCode(() -> asUser(service::options), "COMMON_PERMISSION_DENIED", 403);
        verifyNoInteractions(store);
    }

    @Test
    void badSearchStatusSettlementAndRangeAreRefusedBeforeTheCount() {
        when(store.settleOptions()).thenReturn(List.of(new SettleOption("REFUND", "Refund")));
        assertCode(() -> asUser(() -> service.list(only(" a ", null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT", 400);
        assertCode(() -> asUser(() -> service.list(only(null, "DONE", null), 0, 25)),
                "RETURNS_CREDIT_NOTE_STATUS_INVALID", 400);
        assertCode(() -> asUser(() -> service.list(only(null, null, "GIFT"), 0, 25)),
                "RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID", 400);
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, null, null, d, d.minusDays(1)), 0,
                25)), "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID", 400);
        verify(store, never()).summary(any(), any());
    }

    @Test
    void anUnknownBranchOrCustomerIsA404() {
        UUID other = UUID.randomUUID();
        when(store.branchExists(tenant, other)).thenReturn(false);
        when(store.customerExists(tenant, other)).thenReturn(false);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, null, other, null, null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND", 404);
        assertCode(() -> asUser(() -> service.list(new Filters(null, null, other, null, null, null, null), 0, 25)),
                "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND", 404);
    }

    @Test
    void summaryCoversTheFilteredSetAndTheActionsAreNotBuilt() {
        when(store.summary(eq(tenant), any())).thenReturn(new Summary(51, new BigDecimal("1234.5"), 3));
        when(store.page(eq(tenant), any(), eq(25), eq(25))).thenReturn(List.of(header("CN/0001", "POSTED")));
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
        var captor = org.mockito.ArgumentCaptor.forClass(SalesCreditNoteStore.Filter.class);
        verify(store).summary(eq(tenant), captor.capture());
        assertThat(captor.getValue().status()).isEqualTo("POSTED");
        assertThat(captor.getValue().pattern()).isEqualTo("%asha%");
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
    void aMissingNoteIs404AndDetailHasNoLinksWhenNoneAreNamed() {
        UUID id = UUID.randomUUID();
        when(store.find(tenant, id)).thenReturn(Optional.empty());
        assertCode(() -> asUser(() -> service.get(id)), "RETURNS_CREDIT_NOTE_NOT_FOUND", 404);
        Header h = header("CN/0002", "DRAFT");
        when(store.find(tenant, h.id())).thenReturn(Optional.of(h));
        var detail = asUser(() -> service.get(h.id()));
        assertThat(detail.salesReturn()).isNull();
        assertThat(detail.invoice()).isNull();
        assertThat(detail.net()).isEqualTo("112.5000");
    }

    @Test
    void optionsComeFromTheStoreNotTheScreen() {
        when(store.settleOptions()).thenReturn(List.of(new SettleOption("REFUND", "Refund")));
        var options = asUser(service::options);
        assertThat(options.statuses()).containsExactly("DRAFT", "POSTED", "CANCELLED");
        assertThat(options.settleModes()).extracting(o -> o.code()).containsExactly("REFUND");
    }
}
