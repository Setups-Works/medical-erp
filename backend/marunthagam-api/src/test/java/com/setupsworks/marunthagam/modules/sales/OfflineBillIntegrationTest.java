package com.setupsworks.marunthagam.modules.sales;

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
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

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
    private static final String CATALOGUE = "/api/v1/pos/offline-catalogue";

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

    /** DSK-02: the counter's offline copy is this business's and this branch's, and a bill priced from it posts only at its total. */
    @Test
    void theOfflineCatalogueIsScopedAndAWrongOfflineTotalIsHeldBack() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offc", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "offd", "pos-terms");
        Shop shop = shop(owner);
        KeyPair keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String device = JsonPath.read(send(owner.bearer(), "/api/v1/sync/devices",
                "{\"branchId\":\"" + shop.branch() + "\",\"name\":\"Counter 2\"}", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(put("/api/v1/sync/devices/" + device + "/key").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"publicKey\":\"" + Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()) + "\"}"))
                .andExpect(status().isNoContent());

        get(owner.bearer(), CATALOGUE + "?deviceId=" + device).andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(shop.branch().toString()))
                .andExpect(jsonPath("$.tenantId").value(owner.tenantId().toString()))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Feverfix 500"))
                .andExpect(jsonPath("$.items[0].barcodes[0]").value("8901234567890"))
                .andExpect(jsonPath("$.items[0].salts[0]").value("paracetamol"))
                .andExpect(jsonPath("$.items[0].gstRate").value("12"))
                .andExpect(jsonPath("$.items[0].blockReason").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[0].batches[0].batchNo").value("EARLY"))
                .andExpect(jsonPath("$.items[0].batches[0].onHandQty").value("10"))
                .andExpect(jsonPath("$.items[0].batches[0].rate").value("112"))
                .andExpect(jsonPath("$.tenders[*].code").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("CREDIT"))))
                .andExpect(jsonPath("$.tenders[*].code").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("VOUCHER"))));
        assertThat(one(owner, "select last_sync_at is not null from device where id = '" + device + "'", Boolean.class)).isTrue();
        get(owner.bearer(), CATALOGUE).andExpect(jsonPath("$.branchId").value(shop.branch().toString()));

        // Another business can read neither by the branch nor by the computer.
        get(other.bearer(), CATALOGUE + "?branchId=" + shop.branch()).andExpect(status().isNotFound());
        get(other.bearer(), CATALOGUE + "?deviceId=" + device).andExpect(status().isNotFound());
        get(staff(owner, "ACCOUNTANT"), CATALOGUE + "?branchId=" + shop.branch()).andExpect(status().isForbidden());

        // The same copy in parts: whole the first time, nothing when the computer has it all, and only what changed after.
        String none = "{\"deviceId\":\"" + device + "\",\"parts\":[]}";
        String first = send(owner.bearer(), CATALOGUE + "/changes", none, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.catalogue.branchId").value(shop.branch().toString()))
                .andExpect(jsonPath("$.catalogue.items.length()").value(0))
                .andExpect(jsonPath("$.parts.length()").value(1))
                .andExpect(jsonPath("$.parts[0].items[0].name").value("Feverfix 500"))
                .andReturn().getResponse().getContentAsString();
        int no = com.jayway.jsonpath.JsonPath.read(first, "$.parts[0].no");
        String hash = com.jayway.jsonpath.JsonPath.read(first, "$.parts[0].hash");
        String held = "{\"deviceId\":\"" + device + "\",\"parts\":[{\"no\":" + no + ",\"hash\":\"" + hash + "\"},{\"no\":" + ((no + 1) % 256) + ",\"hash\":\"old\"}]}";
        send(owner.bearer(), CATALOGUE + "/changes", held, null).andExpect(jsonPath("$.parts.length()").value(1))
                .andExpect(jsonPath("$.parts[0].no").value((no + 1) % 256)).andExpect(jsonPath("$.parts[0].items.length()").value(0));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update item set rx_required = true where id = ?", shop.item()));
        send(owner.bearer(), CATALOGUE + "/changes", held, null).andExpect(jsonPath("$.parts[0].no").value(no))
                .andExpect(jsonPath("$.parts[0].items[0].blockReason").value("PRESCRIPTION"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update item set rx_required = false where id = ?", shop.item()));
        send(other.bearer(), CATALOGUE + "/changes", none, null).andExpect(status().isNotFound());
        send(staff(owner, "ACCOUNTANT"), CATALOGUE + "/changes", "{\"branchId\":\"" + shop.branch() + "\",\"parts\":[]}", null).andExpect(status().isForbidden());
        send(owner.bearer(), CATALOGUE + "/changes", "{\"parts\":[{\"no\":9999,\"hash\":\"x\"}]}", null).andExpect(status().isBadRequest());

        // A medicine that needs a prescription is named, so the counter refuses it offline.
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set rx_required = true where id = ?", shop.item()));
        get(owner.bearer(), CATALOGUE + "?deviceId=" + device).andExpect(jsonPath("$.items[0].blockReason").value("PRESCRIPTION"));
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set rx_required = false where id = ?", shop.item()));

        String lines = "\"branchId\":\"" + shop.branch() + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112.00\"}]";
        String right = "{" + lines + ",\"offline\":{\"priced\":true,\"total\":\"112.00\"}}";
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), right, right), null)
                .andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("9");

        // The counter took less than the server now comes to (a price or rate changed): kept, nothing moves.
        String stale = "{" + lines + ",\"offline\":{\"priced\":true,\"total\":\"100.00\"}}";
        UUID heldBill = UUID.randomUUID();
        send(owner.bearer(), OFFLINE, envelope(keys, device, heldBill, stale, stale), null)
                .andExpect(jsonPath("$.status").value("QUARANTINED"))
                .andExpect(jsonPath("$.reasonCode").value("SALES_POS_OFFLINE_TOTAL_MISMATCH"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("9");
        send(owner.bearer(), OFFLINE + "/" + heldBill + "/retry", "{}", null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");
    }


    /** POS-15, ADR-0034: a computer's own numbers, credit to saved customers and goods taken back, all without a connection. */
    @Test
    void aComputerNumbersSellsOnCreditAndTakesGoodsBackOffline() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offe", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "offf", "pos-terms");
        Shop shop = shop(owner);
        for (String type : new String[] { "SR", "CN" }) {
            send(owner.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"" + type + "\",\"fyId\":\""
                    + shop.fy() + "\",\"prefix\":\"" + type + "\",\"padding\":5}", null).andExpect(status().isCreated());
        }
        UUID customer = customer(owner, "Asha Synthetic", new BigDecimal("200"));
        UUID patient = customer(owner, "Bala Synthetic", null);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into customer_health (id, tenant_id, party_id, payload_ciphertext, payload_nonce, wrapped_data_key, wrapping_key_id,
                                             created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'test', now(), now())""", Uuids.v7(), owner.tenantId(), patient, new byte[] { 1 }, new byte[12],
                new byte[] { 1 }));
        KeyPair keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String device = device(owner, shop, keys, "Counter 3");
        String second = device(owner, shop, KeyPairGenerator.getInstance("Ed25519").generateKeyPair(), "Counter 4");

        // An app that doesn't ask gets nothing new; one that does gets its series, the customers and no patient.
        String old = "{\"deviceId\":\"" + device + "\",\"parts\":[]}";
        send(owner.bearer(), CATALOGUE + "/changes", old, null).andExpect(jsonPath("$.extras").value(org.hamcrest.Matchers.nullValue()));
        String extras = send(owner.bearer(), CATALOGUE + "/changes", asking(device, "", ""), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.extras.series.length()").value(2))
                .andExpect(jsonPath("$.extras.series[?(@.docType == 'INV')].nextValue").value(1))
                .andExpect(jsonPath("$.extras.customers.length()").value(1))
                .andExpect(jsonPath("$.extras.customers[0].name").value("Asha Synthetic"))
                .andExpect(jsonPath("$.extras.customers[0].creditLeft").value("200"))
                .andExpect(jsonPath("$.extras.credit.code").value("CREDIT"))
                .andExpect(jsonPath("$.extras.returns.bills.length()").value(0))
                .andExpect(jsonPath("$.extras.returns.reasons").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String start = JsonPath.<java.util.List<String>>read(extras, "$.extras.series[?(@.docType == 'INV')].start").getFirst();
        String credits = JsonPath.<java.util.List<String>>read(extras, "$.extras.series[?(@.docType == 'CN')].start").getFirst();
        assertThat(start).startsWith("D1/");
        assertThat(credits).startsWith("R1/");
        send(owner.bearer(), CATALOGUE + "/changes", asking(second, "", ""), null)
                .andExpect(jsonPath("$.extras.series[?(@.docType == 'INV')].start").value(start.replace("D1/", "D2/")));
        send(owner.bearer(), CATALOGUE + "/changes", asking(device, JsonPath.read(extras, "$.extras.customersHash"),
                JsonPath.read(extras, "$.extras.returnsHash")), null)
                .andExpect(jsonPath("$.extras.customers").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.extras.returns").value(org.hamcrest.Matchers.nullValue()));
        send(other.bearer(), CATALOGUE + "/changes", asking(device, "", ""), null).andExpect(status().isNotFound());

        // The printed number is the bill's number; the same one on another bill waits for a manager, who posts it with the branch's.
        String first = bill(shop, "", "CASH", start + "00001");
        UUID key = UUID.randomUUID();
        send(owner.bearer(), OFFLINE, envelope(keys, device, key, first, first), null)
                .andExpect(jsonPath("$.status").value("POSTED")).andExpect(jsonPath("$.docNo").value(start + "00001"));
        UUID twice = UUID.randomUUID();
        send(owner.bearer(), OFFLINE, envelope(keys, device, twice, first, first), null)
                .andExpect(jsonPath("$.reasonCode").value("SALES_POS_OFFLINE_NUMBER_USED"));
        String foreign = bill(shop, "", "CASH", start.replace("D1/", "D2/") + "00001");
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), foreign, foreign), null)
                .andExpect(jsonPath("$.reasonCode").value("TENANCY_DEVICE_NUMBER_INVALID"));
        send(owner.bearer(), OFFLINE + "/" + twice + "/retry", "{}", null).andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("INV/")));
        send(owner.bearer(), CATALOGUE + "/changes", asking(device, "", ""), null)
                .andExpect(jsonPath("$.extras.series[?(@.docType == 'INV')].nextValue").value(2))
                .andExpect(jsonPath("$.extras.returns.bills.length()").value(2))
                .andExpect(jsonPath("$.extras.returns.bills[?(@.docNo == '" + start + "00001')].key").value(key.toString()))
                .andExpect(jsonPath("$.extras.returns.bills[0].lines[0].total").value("112"));

        // The second credit bill goes past the limit: the goods are gone, so it posts and the people who manage credit are told.
        String credit = bill(shop, "\"partyId\":\"" + customer + "\",", "CREDIT", null);
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), credit, credit), null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(one(owner, "select count(*) from notification where kind = 'OFFLINE_CREDIT'", Long.class)).isZero();
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), credit, credit), null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(one(owner, "select count(*) from notification where kind = 'OFFLINE_CREDIT'", Long.class)).isPositive();
        send(owner.bearer(), CATALOGUE + "/changes", asking(device, "", ""), null)
                .andExpect(jsonPath("$.extras.customers[0].creditLeft").value("0"))
                .andExpect(jsonPath("$.extras.returns.bills.length()").value(2));

        // Goods back against the bill by the key the computer knows: stock, credit note number, once.
        BigDecimal before = onHand(owner, shop.early());
        String half = goodsBack(shop, key, "0.5", "56.00", credits + "00001");
        UUID back = UUID.randomUUID();
        String sent = envelope(keys, device, back, half, half);
        send(staff(owner, "ACCOUNTANT"), OFFLINE, sent, null).andExpect(status().isForbidden());
        send(owner.bearer(), OFFLINE, sent, null).andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.kind").value("RETURN")).andExpect(jsonPath("$.docNo").value(credits + "00001"));
        send(owner.bearer(), OFFLINE, sent, null).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(onHand(owner, shop.early()).subtract(before)).isEqualByComparingTo("0.5");
        assertThat(one(owner, "select count(*) from sales_credit_note", Long.class)).isEqualTo(1);

        // More than was sold, or a bill that never arrived: nothing moves.
        String more = goodsBack(shop, key, "1", "112.00", null);
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), more, more), null)
                .andExpect(jsonPath("$.reasonCode").value("RETURNS_QTY_EXCEEDS_SOLD"));
        String unknown = goodsBack(shop, UUID.randomUUID(), "1", "112.00", null);
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), unknown, unknown), null)
                .andExpect(jsonPath("$.reasonCode").value("RETURNS_OFFLINE_BILL_MISSING"));
        String wrong = goodsBack(shop, key, "0.5", "50.00", null);
        send(owner.bearer(), OFFLINE, envelope(keys, device, UUID.randomUUID(), wrong, wrong), null)
                .andExpect(jsonPath("$.reasonCode").value("RETURNS_OFFLINE_TOTAL_MISMATCH"));
        assertThat(one(owner, "select count(*) from sales_credit_note", Long.class)).isEqualTo(1);
    }

    private static String asking(String device, String customers, String returns) {
        return "{\"deviceId\":\"" + device + "\",\"parts\":[],\"customersHash\":\"" + customers + "\",\"returnsHash\":\"" + returns + "\"}";
    }

    private static String bill(Shop shop, String party, String tender, String docNo) {
        return "{\"branchId\":\"" + shop.branch() + "\"," + party + "\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"" + tender + "\",\"amount\":\"112.00\"}],\"offline\":{\"priced\":true,\"total\":\"112.00\""
                + (docNo == null ? "" : ",\"docNo\":\"" + docNo + "\"") + "}}";
    }

    private String goodsBack(Shop shop, UUID billKey, String qty, String total, String docNo) {
        String reason = jdbc.queryForObject("select code from lookup_option where list_code = 'sales_return_reason' and active order by sort_order limit 1", String.class);
        return "{\"kind\":\"RETURN\",\"branchId\":\"" + shop.branch() + "\",\"billKey\":\"" + billKey + "\",\"reasonCode\":\"" + reason
                + "\",\"returnLines\":[{\"lineNo\":1,\"qty\":\"" + qty + "\",\"saleable\":true}],\"offline\":{\"total\":\"" + total + "\""
                + (docNo == null ? "" : ",\"docNo\":\"" + docNo + "\"") + "}}";
    }

    private UUID customer(SignedUp who, String name, BigDecimal limit) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, credit_limit, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, ?, true, now(), now())""", id, who.tenantId(), name, limit));
        return id;
    }

    private String device(SignedUp who, Shop shop, KeyPair keys, String name) throws Exception {
        String id = JsonPath.read(send(who.bearer(), "/api/v1/sync/devices", "{\"branchId\":\"" + shop.branch() + "\",\"name\":\"" + name + "\"}", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(put("/api/v1/sync/devices/" + id + "/key").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"publicKey\":\"" + Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()) + "\"}")).andExpect(status().isNoContent());
        return id;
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
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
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
