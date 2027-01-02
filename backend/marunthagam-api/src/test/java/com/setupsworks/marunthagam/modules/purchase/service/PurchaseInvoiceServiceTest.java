package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseBranch;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice.Amounts;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice.Numbers;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseInvoiceFilter;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseInvoiceMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

/** The list's rules with the repository faked: search / status / date checks, order, paging, text. */
class PurchaseInvoiceServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final PurchaseInvoiceRepository invoices = mock(PurchaseInvoiceRepository.class);
    private final PurchaseInvoiceService service = new PurchaseInvoiceService(invoices,
            Mappers.getMapper(PurchaseInvoiceMapper.class));

    private <T> T asUser(Supplier<T> work) {
        return TenantContext.callAs(tenant, UUID.randomUUID(), work);
    }

    private static PurchaseInvoiceFilter only(String status, String q) {
        return new PurchaseInvoiceFilter(status, null, null, q, null, null);
    }

    private void assertRefused(PurchaseInvoiceFilter filter, String code) {
        assertThatThrownBy(() -> asUser(() -> service.list(filter, 0, 25))).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo(code);
                    assertThat(e.status().value()).isEqualTo(400);
                });
    }

    @Test
    void shortSearchBadStatusAndBackwardsRangeAreRefusedBeforeTheRepository() {
        assertRefused(only(null, " a "), "PURCHASE_SEARCH_TOO_SHORT");
        assertRefused(only("CANCELLED", null), "PURCHASE_INVOICE_STATUS_INVALID");
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertRefused(new PurchaseInvoiceFilter(null, null, null, null, d, d.minusDays(1)),
                "PURCHASE_INVOICE_DATE_RANGE_INVALID");
        verifyNoInteractions(invoices);
    }

    @Test
    void mapsRowsToMoneyTextAtFourDecimalsAndWorksOutPages() {
        PurchaseBranch branch = mock(PurchaseBranch.class);
        PurchaseSupplier supplier = mock(PurchaseSupplier.class);
        when(branch.getName()).thenReturn("Main");
        when(supplier.getName()).thenReturn("Alpha");
        PurchaseInvoice invoice = new PurchaseInvoice(UUID.randomUUID(), tenant, branch, supplier,
                new Numbers(UUID.randomUUID(), "PI/26-27/00001", LocalDate.of(2026, 12, 1), "S-1",
                        LocalDate.of(2026, 11, 30)), null,
                new Amounts(new BigDecimal("100"), new BigDecimal("2.75"), new BigDecimal("2.75"), BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("105.50")),
                null, null, Instant.parse("2026-12-01T05:00:00Z"));
        when(invoices.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(invoice), PageRequest.of(1, 25), 26));

        var page = asUser(() -> service.list(only("  ", "   "), 1, 25));

        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(invoices).findAll(any(Specification.class), asked.capture());
        assertThat(asked.getValue().getOffset()).isEqualTo(25);
        assertThat(asked.getValue().getSort()).hasToString("docDate: DESC,id: DESC");
        assertThat(page.totalItems()).isEqualTo(26);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.page()).isEqualTo(1);
        var item = page.items().get(0);
        assertThat(item.branchName()).isEqualTo("Main");
        assertThat(item.supplierName()).isEqualTo("Alpha");
        assertThat(item.status()).isEqualTo("DRAFT");
        assertThat(item.taxableTotal()).isEqualTo("100.0000");
        assertThat(item.taxTotal()).isEqualTo("5.5000");
        assertThat(item.discountTotal()).isEqualTo("0.0000");
        assertThat(item.grandTotal()).isEqualTo("105.5000");
    }
}
