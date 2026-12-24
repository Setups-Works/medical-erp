package com.setupsworks.marunthagam.common.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;

/** Permission, the row cap, the audit entry, batching and the file name of the shared export engine. */
class ReportExporterTest {

    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    // 2026-12-03 20:00 UTC is already 4 December in India: the file name uses the local day.
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T20:00:00Z"), ZoneOffset.UTC);

    private ReportExporter exporter(int maxRows, int batchSize) {
        return new ReportExporter(new ReportExportProperties(maxRows, batchSize), permissions, audit, clock,
                mock(PlatformTransactionManager.class));
    }

    private static Export export(long total, List<int[]> calls) {
        return new Export("reporting.x.export", "things", "the things", List.of("A"), () -> total, (offset, limit) -> {
            calls.add(new int[] { offset, limit });
            List<List<String>> rows = new ArrayList<>();
            for (int i = 0; i < limit; i++) {
                rows.add(List.of("r" + (offset + i)));
            }
            return rows;
        }, Map.of("branchId", "b1"));
    }

    @Test
    void permissionIsCheckedFirstAndNothingIsOpened() throws Exception {
        org.mockito.Mockito.doThrow(new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require("reporting.x.export");
        Sink sink = mock(Sink.class);

        assertThatThrownBy(() -> exporter(10, 2).export(export(1, new ArrayList<>()), sink))
                .isInstanceOf(MarunthagamException.class);

        verify(sink, never()).open(any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void tooManyRowsIsRefusedBeforeTheFileOpensAndWithoutAnAuditEntry() throws Exception {
        Sink sink = mock(Sink.class);

        assertThatThrownBy(() -> exporter(3, 2).export(export(4, new ArrayList<>()), sink))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(e.code()).isEqualTo("REPORTING_EXPORT_TOO_LARGE");
                });

        verify(sink, never()).open(any(), any());
        verify(audit, never()).record(any());
    }

    @Test
    void readsInBatchesWritesHeaderAndRowsAndAudits() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<int[]> calls = new ArrayList<>();
        String[] name = new String[1];

        long rows = exporter(10, 2).export(export(5, calls), (filename, type) -> {
            name[0] = filename;
            assertThat(type).isEqualTo("text/csv;charset=UTF-8");
            return out;
        });

        assertThat(rows).isEqualTo(5);
        assertThat(name[0]).isEqualTo("things-20261204.csv");
        assertThat(calls).extracting(c -> c[0] + ":" + c[1]).containsExactly("0:2", "2:2", "4:1");
        assertThat(out.toString(java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("﻿A\r\nr0\r\nr1\r\nr2\r\nr3\r\nr4\r\n");
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo(AuditAction.EXPORT);
        assertThat(event.getValue().summary()).isEqualTo("Downloaded the things (5 rows)");
        assertThat(event.getValue().after()).isEqualTo(Map.of("branchId", "b1", "rows", 5L));
    }
}
