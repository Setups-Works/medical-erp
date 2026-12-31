package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * NPPA ceiling prices (/api/v1/compliance/ceiling-prices, CMP-12) on PostgreSQL 17: record / end rules, overlap,
 * idempotency, search, the effective-entry check, the MRP check report (OVER / WITHIN / NO_RATE), database
 * constraints, audit, permissions and cross-tenant isolation. Synthetic data only; the prices below are invented
 * test numbers, not NPPA values.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CeilingPriceIntegrationTest {

    private static final String URL = "/api/v1/compliance/ceiling-prices";
    private static final LocalDate TODAY = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));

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

    @Test
    void recordEndAndSearch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ceilowner", "items-terms");
        UUID a = item(owner, "Test Tablet A", null);
        UUID b = item(owner, "Test Syrup B", null);

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.activeCount").value(0));
        call(get(URL + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ADVISORY"))
                .andExpect(jsonPath("$.limits.notificationNoMax").value(100))
                .andExpect(jsonPath("$.limits.searchMinChars").value(2));

        UUID key = UUID.randomUUID();
        String body = create(a, "12.5", TODAY.minusDays(30), "S.O. 1 (E)  TEST", TODAY.minusDays(40), "  from the test list ");
        String json = record(owner, body, key).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.ceilingPrice").value("12.5000")).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.itemName").value("Test Tablet A"))
                .andExpect(jsonPath("$.notificationNo").value("S.O. 1 (E) TEST"))
                .andExpect(jsonPath("$.note").value("from the test list")).andExpect(jsonPath("$.validTo").isEmpty())
                .andReturn().getResponse().getContentAsString();
        UUID first = UUID.fromString(JsonPath.read(json, "$.id"));

        // The same key replays the first entry; the same key for other values is refused.
        record(owner, body, key).andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(first.toString()));
        record(owner, create(a, "13", TODAY.minusDays(30), "X", TODAY.minusDays(40), null), key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        assertThat(count(owner, "select count(*) from compliance_ceiling_price")).isEqualTo(1);

        // Field errors, all at once; the rules with their own codes.
        record(owner, "{\"notificationNo\":\" \"}", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(5))
                .andExpect(jsonPath("$.errors[?(@.field == 'notificationNo')].message")
                        .value("Enter the notification number."));
        for (String price : new String[] { "0", "-1", "1.00001", "10000001", "\"12,5\"" }) {
            record(owner, create(b, price, TODAY, "N1", TODAY, null), null).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_PRICE_INVALID"))
                    .andExpect(jsonPath("$.field").value("ceilingPrice"));
        }
        record(owner, create(b, "5", LocalDate.of(1999, 12, 31), "N1", TODAY, null), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_DATE_INVALID"))
                .andExpect(jsonPath("$.field").value("validFrom"));
        record(owner, create(b, "5", TODAY, "N1", TODAY.plusDays(1), null), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_DATE_INVALID"))
                .andExpect(jsonPath("$.field").value("notificationDate"));
        record(owner, create(UUID.randomUUID(), "5", TODAY, "N1", TODAY, null), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_ITEM_NOT_FOUND"));

        // One ceiling per medicine on any day: an open-ended entry blocks a later start and the same start.
        record(owner, create(a, "9", TODAY, "N2", TODAY, null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_OVERLAP"));
        record(owner, create(a, "9", TODAY.minusDays(30), "N2", TODAY, null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_OVERLAP"));
        record(owner, create(a, "9", TODAY.minusDays(60), "N2", TODAY, null), null).andExpect(status().isConflict());

        // End it: not before its start, needs If-Match, once only.
        end(owner, first, 0, TODAY.minusDays(31)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_END_DATE_INVALID"));
        end(owner, first, 7, TODAY.plusDays(5)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(URL + "/" + first + "/end").contentType(MediaType.APPLICATION_JSON)
                .content("{\"validTo\":\"" + TODAY.plusDays(5) + "\"}"), owner).andExpect(status().isPreconditionRequired());
        call(post(URL + "/" + first + "/end").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{}"), owner).andExpect(status().isBadRequest());
        end(owner, first, 0, TODAY.plusDays(5)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.validTo").value(TODAY.plusDays(5).toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        end(owner, first, 1, TODAY.plusDays(6)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_ALREADY_ENDED"));

        // A revision starts the day after the end; the end day itself still overlaps.
        record(owner, create(a, "11", TODAY.plusDays(5), "N3", TODAY, null), null).andExpect(status().isConflict());
        UUID second = id(record(owner, create(a, "11", TODAY.plusDays(6), "N3", TODAY, null), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("UPCOMING")));
        UUID other = id(record(owner, create(b, "40.25", TODAY.minusDays(10), "N4 other", TODAY.minusDays(10), null), null)
                .andExpect(status().isCreated()));
        end(owner, other, 0, TODAY.minusDays(1)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENDED"));

        // List, summary and filters.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.summary.activeCount").value(1))
                .andExpect(jsonPath("$.summary.upcomingCount").value(1)).andExpect(jsonPath("$.summary.endedCount").value(1))
                .andExpect(jsonPath("$.items[0].id").value(second.toString()));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.toString()));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?itemId=" + b), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=syrup"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=n4 oth"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_SEARCH_TOO_SHORT"));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?page=2147483647&size=200"), owner).andExpect(jsonPath("$.items.length()").value(0));

        // The effective entry for a date, or none.
        call(get(URL + "/check?itemId=" + a), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.entry.id").value(first.toString()));
        call(get(URL + "/check?itemId=" + a + "&date=" + TODAY.plusDays(6)), owner)
                .andExpect(jsonPath("$.entry.id").value(second.toString()))
                .andExpect(jsonPath("$.entry.ceilingPrice").value("11.0000"));
        call(get(URL + "/check?itemId=" + a + "&date=" + TODAY.minusDays(60)), owner)
                .andExpect(jsonPath("$.entry").isEmpty());
        call(get(URL + "/check?itemId=" + b), owner).andExpect(jsonPath("$.entry").isEmpty());
        call(get(URL + "/check"), owner).andExpect(status().isBadRequest());

        // Every write is audited: 4 records and 2 ends.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CEILING_PRICE'")).isEqualTo(5);

        // The database holds the rules too.
        for (String sql : new String[] {
                "update compliance_ceiling_price set ceiling_price = 1 where id = ?",
                "update compliance_ceiling_price set valid_from = valid_from - 1 where id = ?",
                "update compliance_ceiling_price set notification_no = 'X' where id = ?",
                "update compliance_ceiling_price set valid_to = valid_to + 1 where id = ?",
                "update compliance_ceiling_price set valid_to = valid_from - 1 where id = ?",
                "delete from compliance_ceiling_price where id = ?" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                    () -> jdbc.update(sql, first))).as(sql).isInstanceOf(Exception.class);
        }
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into compliance_ceiling_price (id, tenant_id, item_id, ceiling_price, valid_from, valid_to,
                    notification_no, notification_date, created_at, updated_at)
                values (?, ?, ?, 5, ?, null, 'N9', ?, now(), now())""", Uuids.v7(), owner.tenantId(), a,
                TODAY.plusDays(1), TODAY))).as("overlap trigger").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into compliance_ceiling_price (id, tenant_id, item_id, ceiling_price, valid_from,
                    notification_no, notification_date, created_at, updated_at)
                values (?, ?, ?, 0, ?, 'N9', ?, now(), now())""", Uuids.v7(), owner.tenantId(), b, TODAY, TODAY)))
                .as("price check").isInstanceOf(Exception.class);
    }

    /** A double click or a retry that overtakes the first request: both wait their turn, one entry is made. */
    @Test
    void theSameRequestTwiceAtOnceMakesOneEntry() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ceiltwice", "items-terms");
        UUID key = UUID.randomUUID();
        String body = create(item(owner, "Test Twice", null), "12.5", TODAY, "N20", TODAY, null);
        List<Integer> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> sent = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                sent.add(pool.submit(() -> record(owner, body, key).andReturn().getResponse().getStatus()));
            }
            for (Future<Integer> f : sent) {
                answers.add(f.get(60, TimeUnit.SECONDS));
            }
        }
        assertThat(answers).containsExactlyInAnyOrder(201, 200, 200, 200);
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void mrpCheckReport() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ceilmrp", "items-terms");
        UUID rate = createRate(owner, "12", "2020-01-01");
        createHsn(owner, "3004", rate, "2020-01-01");
        UUID branch1 = branch(owner, "MAIN", true);
        UUID branch2 = branch(owner, "SEC", false);
        UUID withRate = item(owner, "Test Priced Tablet", "3004");
        UUID noHsn = item(owner, "Test Unlisted Syrup", null);
        UUID noMapping = item(owner, "Test Other HSN", "3005");
        UUID noCeiling = item(owner, "Test No Ceiling", "3004");
        UUID endedCeiling = item(owner, "Test Ended Ceiling", "3004");

        UUID over = batch(owner, branch1, withRate, "B-OVER", "224", "5");
        UUID within = batch(owner, branch1, withRate, "B-WITHIN", "100", "5");
        UUID otherBranch = batch(owner, branch2, withRate, "B-SEC", "112", "2");
        batch(owner, branch1, withRate, "B-EMPTY", "500", "0");
        batch(owner, branch1, withRate, "B-NOBALANCE", "500", null);
        batch(owner, branch1, noHsn, "B-NOHSN", "30", "3");
        batch(owner, branch1, noMapping, "B-NOMAP", "30", "3");
        batch(owner, branch1, noCeiling, "B-NOCEIL", "9999", "3");
        batch(owner, branch1, endedCeiling, "B-ENDED", "9999", "3");

        // Before any ceiling the report is empty.
        call(get(URL + "/mrp-check"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.mode").value("ADVISORY")).andExpect(jsonPath("$.summary.overCount").value(0));

        for (UUID i : new UUID[] { withRate, noHsn, noMapping }) {
            record(owner, create(i, "100", TODAY.minusDays(5), "TEST-" + i.toString().substring(0, 8), TODAY.minusDays(9),
                    null), null).andExpect(status().isCreated());
        }
        UUID old = id(record(owner, create(endedCeiling, "1", TODAY.minusDays(20), "TEST-OLD", TODAY.minusDays(30), null),
                null).andExpect(status().isCreated()));
        end(owner, old, 0, TODAY.minusDays(10)).andExpect(status().isOk());

        // 224 / 1.12 = 200.0000 against 100 -> OVER by 100; 100 / 1.12 = 89.2857 -> WITHIN; 112 / 1.12 = 100 -> WITHIN.
        call(get(URL + "/mrp-check"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.summary.overCount").value(1)).andExpect(jsonPath("$.summary.withinCount").value(2))
                .andExpect(jsonPath("$.summary.noRateCount").value(2))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].result").value("OVER"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].mrpExGst").value("200.0000"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].excess").value("100.0000"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].gstRate").value("12.0000"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].ceilingPrice").value("100.0000"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-OVER')].branchName").value("Branch MAIN"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-WITHIN')].result").value("WITHIN"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-WITHIN')].mrpExGst").value("89.2857"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-WITHIN')].excess").value("0.0000"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-SEC')].result").value("WITHIN"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-NOHSN')].result").value("NO_RATE"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-NOHSN')].mrpExGst").value(org.hamcrest.Matchers.contains((Object) null)))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-NOMAP')].result").value("NO_RATE"))
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-EMPTY')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-NOBALANCE')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-NOCEIL')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.batchNo == 'B-ENDED')]").isEmpty());

        call(get(URL + "/mrp-check?status=OVER"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(over.toString()))
                .andExpect(jsonPath("$.summary.withinCount").value(2));
        call(get(URL + "/mrp-check?status=NO_RATE"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "/mrp-check?status=WITHIN"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "/mrp-check?status=BOGUS"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/mrp-check?branchId=" + branch2), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchId").value(otherBranch.toString()))
                .andExpect(jsonPath("$.summary.overCount").value(0));
        call(get(URL + "/mrp-check?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "/mrp-check?page=2147483647&size=200"), owner).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(within).isNotNull();

        // A rate that ends leaves its medicines without a rate: never guessed.
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update hsn_tax set valid_to = ? where hsn = '3004'", TODAY.minusDays(1)));
        call(get(URL + "/mrp-check"), owner).andExpect(jsonPath("$.summary.noRateCount").value(5))
                .andExpect(jsonPath("$.summary.overCount").value(0));
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ceilsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ceilsb", "items-terms");
        UUID itemA = item(a, "Test Tenant A Tablet", null);
        UUID itemB = item(b, "Test Tenant B Tablet", null);
        UUID branchA = branch(a, "MAIN", true);
        batch(a, branchA, itemA, "B1", "50", "4");
        UUID idA = id(record(a, create(itemA, "10", TODAY, "NA1", TODAY, null), null).andExpect(status().isCreated()));

        // Another tenant sees none of it, gets 404 on end, cannot use the medicine, and may record its own.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.activeCount").value(0));
        call(get(URL + "?itemId=" + itemA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=NA1"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/check?itemId=" + itemA), b).andExpect(jsonPath("$.entry").isEmpty());
        call(get(URL + "/mrp-check"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/mrp-check?branchId=" + branchA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b).andExpect(status().isOk());
        end(b, idA, 0, TODAY.plusDays(1)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_NOT_FOUND"));
        record(b, create(itemA, "10", TODAY, "NB1", TODAY, null), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CEILING_ITEM_NOT_FOUND"));
        record(b, create(itemB, "10", TODAY, "NA1", TODAY, null), null).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));

        // Sign-in is required.
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/mrp-check")).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());

        // The pharmacist may do everything; an accountant (or billing operator) nothing.
        String pharmacist = staffBearer(a, "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", pharmacist)).andExpect(status().isOk());
        mvc.perform(get(URL + "/mrp-check").header("Authorization", pharmacist)).andExpect(status().isOk());
        UUID itemC = item(a, "Test Pharmacist Tablet", null);
        mvc.perform(post(URL).header("Authorization", pharmacist).contentType(MediaType.APPLICATION_JSON)
                .content(create(itemC, "3", TODAY, "NP1", TODAY, null))).andExpect(status().isCreated());
        for (String role : new String[] { "ACCOUNTANT", "BILLING_OPERATOR" }) {
            String bearer = staffBearer(a, role);
            for (String path : new String[] { "", "/options", "/mrp-check", "/check?itemId=" + itemA }) {
                mvc.perform(get(URL + path).header("Authorization", bearer)).andExpect(status().isForbidden());
            }
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(create(itemA, "10", TODAY.plusDays(40), "NX", TODAY, null))).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/" + idA + "/end").header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"validTo\":\"" + TODAY.plusDays(1) + "\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private static String create(UUID item, String price, LocalDate from, String notificationNo, LocalDate notifiedOn,
            String note) {
        return "{\"itemId\":\"%s\",\"ceilingPrice\":%s,\"validFrom\":\"%s\",\"notificationNo\":\"%s\","
                .formatted(item, price, from, notificationNo)
                + "\"notificationDate\":\"%s\"%s}".formatted(notifiedOn, note == null ? "" : ",\"note\":\"" + note + "\"");
    }

    private ResultActions record(SignedUp who, String json, UUID key) throws Exception {
        MockHttpServletRequestBuilder req = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (key != null) {
            req = req.header("Idempotency-Key", key.toString());
        }
        return call(req, who);
    }

    private ResultActions end(SignedUp who, UUID id, long version, LocalDate validTo) throws Exception {
        return call(post(URL + "/" + id + "/end").header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"validTo\":\"" + validTo + "\"}"), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private UUID createRate(SignedUp who, String rate, String from) throws Exception {
        String res = call(post("/api/v1/tax-rates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rate\":\"%s\",\"validFrom\":\"%s\"}".formatted(rate, from)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private void createHsn(SignedUp who, String hsn, UUID rate, String from) throws Exception {
        call(post("/api/v1/hsn-rates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hsn\":\"%s\",\"taxRateId\":\"%s\",\"validFrom\":\"%s\"}".formatted(hsn, rate, from)), who)
                .andExpect(status().isCreated());
    }

    private UUID item(SignedUp who, String name, String hsn) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), name, hsn));
        return id;
    }

    /** A branch; the first call also creates the company. The name is "Branch " + code. */
    private UUID branch(SignedUp who, String code, boolean head) {
        UUID branch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.query("select id from company where tenant_id = ?", (rs, n) -> rs.getObject(1, UUID.class),
                    who.tenantId()).stream().findFirst().orElse(null);
            if (company == null) {
                company = Uuids.v7();
                jdbc.update("""
                        insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin,
                                             city, state_code, created_at, updated_at)
                        values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001',
                                'Chennai', '33', now(), now())""", company, who.tenantId());
            }
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())""", branch,
                    who.tenantId(), company, "Branch " + code, code, head);
            return null;
        });
        return branch;
    }

    /** A batch with this MRP; {@code qty} null = no stock balance row at all. */
    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo, String mrp, String qty) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at,
                                       updated_at)
                    values (?, ?, ?, ?, ?, ?, ?::numeric, 'ACTIVE', now(), now())""", id, who.tenantId(), branch, item,
                    batchNo, TODAY.plusDays(400), mrp);
            if (qty != null) {
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, ?::numeric, now(), now())""", id, who.tenantId(), branch, qty);
            }
            return null;
        });
        return id;
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
