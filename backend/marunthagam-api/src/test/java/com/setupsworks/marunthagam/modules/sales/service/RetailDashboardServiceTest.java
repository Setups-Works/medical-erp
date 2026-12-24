package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.DayReturns;
import com.setupsworks.marunthagam.modules.sales.repository.RetailDayQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission, uses the India date and shows nothing of a branch the person can't use. */
class RetailDashboardServiceTest {

    private final PermissionChecker permissions = Mockito.mock(PermissionChecker.class);

    private final RetailDayQueries queries = Mockito.mock(RetailDayQueries.class);

    private final DayReturns returns = Mockito.mock(DayReturns.class);

    private final BranchDirectory branches = Mockito.mock(BranchDirectory.class);

    private final BranchAccess access = Mockito.mock(BranchAccess.class);

    /** 00:15 on 24 December in India, still 23 December in UTC. */
    private final RetailDashboardService service = new RetailDashboardService(permissions, queries, returns, branches,
            access, new SalesProperties(366, 5), Clock.fixed(Instant.parse("2026-12-23T18:45:00Z"), ZoneOffset.UTC));

    @Test
    void someoneWithNoBranchSeesZeroAndNoBillIsRead() {
        Mockito.when(access.usable(any(), any(), anyCollection())).thenReturn(Set.of());
        Mockito.when(returns.posted(any(), anyCollection(), any())).thenReturn(new DayReturns.Posted(0, BigDecimal.ZERO));
        Mockito.when(branches.branches(any())).thenReturn(List.of());

        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("sales.dashboard.view");
        Mockito.verifyNoInteractions(queries);
        assertThat(dashboard.date()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(dashboard.tiles()).extracting(RetailDashboardService.RetailTile::value)
                .containsExactly("0.00", "0", "0.00", "0.00", null);
    }
}
