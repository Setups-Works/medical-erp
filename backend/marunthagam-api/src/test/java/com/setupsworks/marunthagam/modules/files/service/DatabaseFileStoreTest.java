package com.setupsworks.marunthagam.modules.files.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.files.repository.StoredFileStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

class DatabaseFileStoreTest {

    private final StoredFileStore rows = mock(StoredFileStore.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final DatabaseFileStore store = new DatabaseFileStore(rows, new FileProperties(1000, 100_000),
            new S3Properties(null, "auto", null, null, null, true, 1000), java.util.Optional.empty(), audit,
            Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC));
    private final UUID tenant = UUID.randomUUID();

    private static byte[] csv() {
        return "name\nA\n".getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void storesACsvWithTheSniffedTypeAndAnAuditEntry() {
        StoredFileInfo info = TenantContext.callAs(tenant, null,
                () -> store.put("IMPORT", "C:\\fakepath\\stock\u0007.csv", csv(), Set.of(FileKind.CSV), 500));

        assertThat(info.kind()).isEqualTo(FileKind.CSV);
        assertThat(info.originalName()).isEqualTo("stock.csv");
        assertThat(info.sizeBytes()).isEqualTo(csv().length);
        assertThat(info.sha256()).hasSize(64).matches("[0-9a-f]+");
        verify(rows).insert(any(), any(), any(), any());
        verify(audit).record(any());
    }

    @Test
    void theCallersLimitAndTheStoresCeilingBothApply() {
        byte[] big = ("name\n" + "x".repeat(600)).getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, null,
                () -> store.put("IMPORT", "a.csv", big, Set.of(FileKind.CSV), 500)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("FILES_TOO_LARGE"));
        byte[] huge = ("name\n" + "x".repeat(1200)).getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> TenantContext.callAs(tenant, null,
                () -> store.put("IMPORT", "a.csv", huge, Set.of(FileKind.CSV), 1_000_000)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("FILES_TOO_LARGE"));
        verify(rows, never()).insert(any(), any(), any(), any());
    }

    @Test
    void aKindTheCallerDidNotAllowIsRefusedEvenIfItIsReal() {
        assertThatThrownBy(() -> TenantContext.callAs(tenant, null,
                () -> store.put("IMPORT", "a.csv", csv(), Set.of(FileKind.XLSX), 500)))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("FILES_TYPE_NOT_ALLOWED"));
        verify(audit, never()).record(any());
    }

    @Test
    void namesAreTidiedForDisplayOnly() {
        assertThat(DatabaseFileStore.tidyName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(DatabaseFileStore.tidyName(null)).isEqualTo("upload");
        assertThat(DatabaseFileStore.tidyName("   ")).isEqualTo("upload");
        assertThat(DatabaseFileStore.tidyName("a".repeat(300))).hasSize(255);
    }
}
