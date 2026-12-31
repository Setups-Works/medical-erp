package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemProductFields;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;

/** Permission, the size cap, the audit entry, batching and the cells of the Medicine export. */
class ItemExportServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final ItemFilter FILTER = new ItemFilter(TENANT, null, null, null, null, true);
    private static final ItemExportService.Request REQUEST = new ItemExportService.Request(null, null, null, null,
            ItemStatusFilter.ACTIVE);

    private final ItemRepository items = mock(ItemRepository.class);
    private final ItemListService list = mock(ItemListService.class);
    private final ItemImportHandler columns = mock(ItemImportHandler.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    // 2026-12-03 20:00 UTC is already 4 December 01:30 in India: the file name uses the local day.
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T20:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        when(list.filter(any(), any(), any(), any(), any())).thenReturn(FILTER);
        when(columns.columns()).thenReturn(List.of(
                new ImportColumn("name", "Medicine name", true, "", ""),
                new ImportColumn("packQuantity", "Pack quantity", false, "", ""),
                new ImportColumn("rxRequired", "Rx required", false, "", "")));
    }

    private ItemExportService service(int maxRows, int batchSize) {
        return new ItemExportService(items, list, columns, new ItemExportProperties(maxRows, batchSize),
                permissions, audit, clock, mock(PlatformTransactionManager.class));
    }

    private static Item row(String name, String quantity, Boolean rx) {
        return new Item(TENANT, new ItemDetails(null, name, null, null, null, null, null, null, null,
                quantity == null ? null : new BigDecimal(quantity), null, null, rx, null, true, null),
                ItemGroups.NONE, ItemProductFields.DEFAULT, null, Instant.EPOCH);
    }

    @Test
    void theExportCentresPermissionIsCheckedFirstAndNothingIsOpenedOrCounted() {
        org.mockito.Mockito.doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require("catalog.item.export");
        ReportExporter.Sink sink = mock(ReportExporter.Sink.class);

        assertThatThrownBy(() -> TenantContext.callAs(TENANT, UUID.randomUUID(), () -> service(10, 5).export("", sink)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMMON_PERMISSION_DENIED"));
        verify(items, never()).count(ArgumentMatchers.<Specification<Item>>any());
    }

    @Test
    void moreThanTheCapIsRefusedBeforeAnyByteOrAuditEntry() throws Exception {
        when(items.count(ArgumentMatchers.<Specification<Item>>any())).thenReturn(11L);
        ItemExportService.Sink sink = mock(ItemExportService.Sink.class);

        assertThatThrownBy(() -> TenantContext.callAs(TENANT, UUID.randomUUID(), () -> service(10, 5).export(REQUEST, ItemExportService.Format.CSV, sink)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(e.code()).isEqualTo("CATALOG_EXPORT_TOO_LARGE");
                });
        verify(sink, never()).open(any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void writesHeaderAndRowsInBatchesAuditsAndNamesTheFileByTheLocalDay() throws Exception {
        when(items.count(ArgumentMatchers.<Specification<Item>>any())).thenReturn(3L);
        when(items.findRange(any(), eq(0), eq(2))).thenReturn(List.of(row("A", "10.000", true), row("B", null, false)));
        when(items.findRange(any(), eq(2), eq(1))).thenReturn(List.of(row("C", "0.500", null)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String[] name = new String[1];

        long written = TenantContext.callAs(TENANT, UUID.randomUUID(), () -> service(10, 2).export(REQUEST, ItemExportService.Format.CSV, (file, type) -> {
            name[0] = file;
            return out;
        }));

        assertThat(written).isEqualTo(3);
        assertThat(name[0]).isEqualTo("medicines-20261204.csv");
        assertThat(new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).substring(1)).isEqualTo(
                "Medicine name,Pack quantity,Rx required\r\nA,10,Yes\r\nB,,No\r\nC,0.5,\r\n");
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo(AuditAction.EXPORT);
        assertThat(event.getValue().summary()).contains("3 medicines");
        verify(items, never()).findRange(any(), eq(3), anyInt());
    }
}
