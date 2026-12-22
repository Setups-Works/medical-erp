package com.setupsworks.meno.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Bills made offline (SEC-02): a good signature posts once; anything else is kept in quarantine. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pos-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class OfflineBillIntegrationTest {

    private static final String OFFLINE = "/api/v1/pos/offline-bills";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    @Test
    void aSignedBillPostsOnceAndABadOrRetiredOneIsQuarantined() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offa", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "offb", "pos-terms");
        Shop shop = shop(owner);
        KeyPair keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String device = JsonPath.read(send(owner.bearer(), "/api/v1/sync/devices",
                "{\"branchId\":\"" + shop.branch() + "\",\"name\":\"Counter 1\"}", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String publicKey = "{\"publicKey\":\"" + Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()) + "\"}";
        mvc.perform(put("/api/v1/sync/devices/" + device + "/key").header("Authorization", other.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(publicKey)).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/sync/devices/" + device + "/key").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(publicKey)).andExpect(status().isNoContent());

        String payload = "{\"branchId\":\"" + shop.branch() + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224.00\"}]}";
        UUID key = UUID.randomUUID();
        String good = envelope(keys, device, key, payload, payload);
        send(owner.bearer(), OFFLINE, good, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.docNo").isNotEmpty());
        send(owner.bearer(), OFFLINE, good, null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");

        // Changed after signing: kept, not posted, and cannot be retried.
        UUID forged = UUID.randomUUID();
        send(owner.bearer(), OFFLINE, envelope(keys, device, forged, payload, payload.replace("224.00", "1.00")), null)
                .andExpect(jsonPath("$.status").value("QUARANTINED")).andExpect(jsonPath("$.reasonCode").value("BAD_SIGNATURE"))
                .andExpect(jsonPath("$.retryable").value(false));
        send(owner.bearer(), OFFLINE + "/" + forged + "/retry", "{}", null)
                .andExpect(jsonPath("$.code").value("SYNC_OFFLINE_BILL_UNSIGNED"));

        mvc.perform(put("/api/v1/sync/devices/" + device).header("Authorization", owner.bearer()).header("If-Match", version(owner, device))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Counter 1\",\"active\":false}"))
                .andExpect(status().isOk());
        UUID late = UUID.randomUUID();
        send(owner.bearer(), OFFLINE, envelope(keys, device, late, payload, payload), null)
                .andExpect(jsonPath("$.reasonCode").value("DEVICE_RETIRED")).andExpect(jsonPath("$.retryable").value(true));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");
        assertThat(one(owner, "select count(*) from notification where kind = 'OFFLINE_BILL_QUARANTINED'", Long.class)).isPositive();

        // Another business sees none of it and can touch none of it.
        get(other.bearer(), OFFLINE).andExpect(jsonPath("$.items").isEmpty());
        send(other.bearer(), OFFLINE + "/" + late + "/retry", "{}", null).andExpect(status().isNotFound());
        send(other.bearer(), OFFLINE + "/" + late + "/dismiss", "{\"resolution\":\"x\"}", null).andExpect(status().isNotFound());

        // A manager who has looked at it posts one and sets the other aside.
        send(owner.bearer(), OFFLINE + "/" + late + "/retry", "{}", null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("6");
        send(owner.bearer(), OFFLINE + "/" + forged + "/dismiss", "{\"resolution\":\"Not a real sale\"}", null)
                .andExpect(jsonPath("$.status").value("DISMISSED"));
        get(owner.bearer(), OFFLINE).andExpect(jsonPath("$.items").isEmpty());
    }

    private String version(SignedUp who, String device) {
        return "\"" + one(who, "select version from device where id = '" + device + "'", Long.class) + "\"";
    }

    private static String envelope(KeyPair keys, String device, UUID key, String signed, String sent) throws Exception {
        String at = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(keys.getPrivate());
        signer.update(String.join("\n", "meno-offline-bill/v1", device, key.toString(), at, signed).getBytes(StandardCharsets.UTF_8));
        return "{\"deviceId\":\"" + device + "\",\"key\":\"" + key + "\",\"issuedAt\":\"" + at + "\",\"payload\":\""
                + sent.replace("\\", "\\\\").replace("\"", "\\\"") + "\",\"signature\":\""
                + Base64.getEncoder().encodeToString(signer.sign()) + "\"}";
    }

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String line(UUID batch, Shop shop, String rest) {
        return "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + batch + "\"," + rest + "}";
    }

    private <T> T one(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, type));
    }

    private BigDecimal onHand(SignedUp who, UUID batch) {
        return one(who, "select qty from stock_balance where batch_id = '" + batch + "'", BigDecimal.class);
    }

    /** A shop with a number series, a medicine with a rate, and two batches of 10 strips at MRP 112. */
    private Shop shop(SignedUp who) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate start = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", shop.fy(), who.tenantId(), company, start,
                    start.plusYears(1).minusDays(1), start);
            UUID maker = Uuids.v7();
            jdbc.update("""
                    insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Acme Labs', true, now(), now())""", maker, who.tenantId());
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Feverfix 500', 'Paracetamol 500 mg', ?, '30049099', 'STRIP', 10, 'Strip of 10',
                            true, now(), now())""", shop.item(), who.tenantId(), maker);
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, '8901234567890', 'EAN13', now(), now())""", Uuids.v7(), who.tenantId(),
                    shop.item());
            for (Object[] b : new Object[][] { { shop.early(), "EARLY", today.plusDays(200) },
                    { shop.late(), "LATE", today.plusDays(500) } }) {
                jdbc.update("""
                        insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status,
                                           created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, 112, 'ACTIVE', now(), now())""", b[0], who.tenantId(),
                        shop.branch(), shop.item(), b[1], b[2]);
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, 10, now(), now())""", b[0], who.tenantId(), shop.branch());
            }
            return null;
        });
        String from = start.toString();
        String rate = JsonPath.read(send(who.bearer(), "/api/v1/tax-rates",
                "{\"rate\":\"12.00\",\"validFrom\":\"" + from + "\"}", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(who.bearer(), "/api/v1/hsn-rates",
                "{\"hsn\":\"30049099\",\"taxRateId\":\"" + rate + "\",\"validFrom\":\"" + from + "\"}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
