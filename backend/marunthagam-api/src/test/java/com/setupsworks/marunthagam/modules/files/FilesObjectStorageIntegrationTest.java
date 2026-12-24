package com.setupsworks.marunthagam.modules.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileLinks;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Files in S3-compatible object storage (Hub #10) against a real S3 server (adobe/s3mock) and PostgreSQL 17: the bytes
 * go to the bucket under "<tenant id>/<file id>" and not into the table, come back unchanged, another tenant can't see
 * the file or get a link, links are signed, expire-limited and really download the bytes, issuing a link is audited, and
 * the database refuses a row with both or neither home for its bytes. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import({TestcontainersConfiguration.class, FilesObjectStorageIntegrationTest.S3.class})
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=files-terms",
        "meno.files.s3.bucket=meno-test",
        "meno.files.s3.region=us-east-1",
        "meno.files.s3.access-key=test-access",
        "meno.files.s3.secret-key=test-secret"
})
@AutoConfigureMockMvc
class FilesObjectStorageIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class S3 {
        @Bean
        GenericContainer<?> s3mock() {
            return new GenericContainer<>(DockerImageName.parse("adobe/s3mock:latest")).withExposedPorts(9090)
                    .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", "meno-test");
        }

        @Bean
        DynamicPropertyRegistrar s3Properties(GenericContainer<?> s3mock) {
            return registry -> registry.add("meno.files.s3.endpoint",
                    () -> "http://" + s3mock.getHost() + ":" + s3mock.getMappedPort(9090));
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    FileStore files;

    @Autowired
    FileLinks links;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    private static byte[] csv() {
        return "name,qty\nParacetamol 500,10\n".getBytes(StandardCharsets.UTF_8);
    }

    private StoredFileInfo put(SignedUp who) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> files.put("IMPORT", "stock.csv", csv(), Set.of(FileKind.CSV), 1_000_000));
    }

    @Test
    void bytesLiveInTheBucketAndComeBackUnchanged() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "filesa", "files-terms");
        StoredFileInfo info = put(a);

        // The row holds a key under the tenant's prefix and no bytes.
        String key = TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.queryForObject("select storage_key from stored_file where id = ?", String.class, info.id()));
        assertThat(key).isEqualTo(a.tenantId() + "/" + info.id());
        Long inline = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from stored_file where id = ? and content is not null", Long.class, info.id()));
        assertThat(inline).isZero();

        var content = TenantContext.callAs(a.tenantId(), a.userId(), () -> files.get(info.id())).orElseThrow();
        assertThat(content.bytes()).isEqualTo(csv());
        assertThat(content.info().sha256()).isEqualTo(info.sha256());
    }

    @Test
    void linksAreSignedShortLivedAuditedAndDownloadTheFile() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "filesb", "files-terms");
        StoredFileInfo info = put(a);

        URI link = TenantContext.callAs(a.tenantId(), a.userId(), () -> links.downloadLink(info.id(), Duration.ofMinutes(2)))
                .orElseThrow();
        assertThat(link.getQuery()).contains("X-Amz-Signature=").contains("X-Amz-Expires=120");
        HttpResponse<byte[]> res = HttpClient.newHttpClient().send(HttpRequest.newBuilder(link).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).isEqualTo(csv());
        assertThat(res.headers().firstValue("Content-Disposition")).hasValueSatisfying(v -> assertThat(v).contains("stock.csv"));

        // Longer than five minutes, zero and negative are refused; nothing is signed.
        for (Duration bad : new Duration[] {Duration.ofMinutes(6), Duration.ZERO, Duration.ofSeconds(-1)}) {
            assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> links.downloadLink(info.id(), bad)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        Long audited = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'FILE' and action = 'EXPORT'", Long.class));
        assertThat(audited).isEqualTo(1);
    }

    @Test
    void anotherTenantSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "filesc", "files-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "filesd", "files-terms");
        StoredFileInfo info = put(a);

        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> files.get(info.id()))).isEmpty();
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> links.downloadLink(info.id(), Duration.ofMinutes(1))))
                .isEmpty();
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> files.get(info.id()))).isPresent();
        // An id that doesn't exist is the same answer.
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> links.downloadLink(UUID.randomUUID(), Duration.ofMinutes(1))))
                .isEmpty();
    }

    @Test
    void theDatabaseKeepsTheRowHonest() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "filese", "files-terms");
        StoredFileInfo info = put(a);
        // Both homes, or a key in another tenant's prefix, are refused.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update("update stored_file set content = ? where id = ?", csv(), info.id())))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update("update stored_file set storage_key = ? where id = ?", UUID.randomUUID() + "/x", info.id())))
                .isInstanceOf(Exception.class);
    }
}
