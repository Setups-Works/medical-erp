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
import java.time.ZoneId;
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
import com.setupsworks.marunthagam.modules.platform.domain.BannedDrugFile;
import com.setupsworks.marunthagam.modules.platform.domain.CsvReader;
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
 * Banned and recalled drugs (/compliance/banned-drugs, CAT-12, CMP-06) on PostgreSQL 17: starts empty, recording rules,
 * duplicates, lifting, search and filters, the check read, Idempotency-Key, audit, database constraints, permissions and
 * cross-tenant isolation on every path. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BannedDrugIntegrationTest {

    private static final String URL = "/api/v1/compliance/banned-drugs";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestcontainersConfiguration.AdminSql admin;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void recordingLiftingAndTheCheck() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bandowner", "items-terms");
        UUID syrup = item(owner, "Test Cough Syrup");

        // Nothing is shipped: the list starts empty.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.activeBanned").value(0))
                .andExpect(jsonPath("$.summary.activeRecalled").value(0)).andExpect(jsonPath("$.summary.lifted").value(0));
        call(get(URL + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ENFORCED"))
                .andExpect(jsonPath("$.kinds[0].code").value("BANNED"))
                .andExpect(jsonPath("$.kinds[1].label").value("Recalled"))
                .andExpect(jsonPath("$.statuses.length()").value(2))
                .andExpect(jsonPath("$.limits.minSearchLength").value(2))
                .andExpect(jsonPath("$.limits.maxPageSize").value(100));

        // A ban, linked to a medicine and tidied.
        UUID ban = id(postJson(owner, entry("BANNED", "  Test   Fixed Combo ", syrup, null, "GSR 1(E)", TODAY.minusDays(30)))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location")).andExpect(jsonPath("$.title").value("Test Fixed Combo"))
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.itemName").value("Test Cough Syrup"))
                .andExpect(jsonPath("$.liftedOn").isEmpty()));
        // A recall names a batch; a ban may not.
        UUID recall = id(postJson(owner, entry("recalled", "Test Syrup recall", syrup, "RB-7", "NOTICE 22", TODAY.minusDays(5)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("RECALLED"))
                .andExpect(jsonPath("$.batchNo").value("RB-7")));
        postJson(owner, entry("BANNED", "Test Other", null, "B1", "GSR 2(E)", TODAY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL"))
                .andExpect(jsonPath("$.field").value("batchNo"));
        // Notice date: not in the future.
        postJson(owner, entry("BANNED", "Test Future", null, null, "GSR 3(E)", TODAY.plusDays(1)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID"));
        // The medicine must exist for this business.
        postJson(owner, entry("BANNED", "Test Ghost", UUID.randomUUID(), null, "GSR 4(E)", TODAY))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_ITEM_NOT_FOUND"));
        // The same notice twice is refused, whatever the case.
        postJson(owner, entry("BANNED", "TEST FIXED COMBO", syrup, null, "gsr 1(e)", TODAY.minusDays(30)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_DUPLICATE"));
        // Field errors, all at once.
        postJson(owner, "{\"kind\":\"other\",\"title\":\" \",\"referenceNo\":\"\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'kind')].message").value("Choose banned or recalled."))
                .andExpect(jsonPath("$.errors[?(@.field == 'title')].message").value("Enter what is banned or recalled."))
                .andExpect(jsonPath("$.errors[?(@.field == 'referenceNo')].message")
                        .value("Enter the gazette or notice number."))
                .andExpect(jsonPath("$.errors[?(@.field == 'notifiedOn')].message").value("Enter the notice date."));

        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Test Syrup recall")) // newest notice first
                .andExpect(jsonPath("$.summary.activeBanned").value(1)).andExpect(jsonPath("$.summary.activeRecalled").value(1));
        call(get(URL + "/" + ban), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""));

        // The check: whole-medicine entries match any batch; a batch entry only its batch (case ignored).
        call(get(URL + "/check?itemId=" + syrup), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(true)).andExpect(jsonPath("$.mode").value("ENFORCED"))
                .andExpect(jsonPath("$.matches.length()").value(1)).andExpect(jsonPath("$.matches[0].id").value(ban.toString()));
        call(get(URL + "/check?itemId=" + syrup + "&batchNo=rb-7"), owner).andExpect(jsonPath("$.matches.length()").value(2));
        call(get(URL + "/check?itemId=" + syrup + "&batchNo=OTHER"), owner).andExpect(jsonPath("$.matches.length()").value(1));
        call(get(URL + "/check?itemId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.blocked").value(false))
                .andExpect(jsonPath("$.matches.length()").value(0));
        call(get(URL + "/check"), owner).andExpect(status().isBadRequest());

        // Lifting: needs If-Match, a valid date and a note; once only; the notice can then be entered again.
        liftJson(owner, ban, 0, "{\"liftedOn\":\"%s\",\"note\":\"Court stay\"}".formatted(TODAY.plusDays(1)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_LIFT_DATE_INVALID"));
        liftJson(owner, ban, 0, "{\"liftedOn\":\"%s\",\"note\":\"Court stay\"}".formatted(TODAY.minusDays(31)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_LIFT_DATE_INVALID"));
        liftJson(owner, ban, 0, "{\"liftedOn\":\"%s\",\"note\":\"x\"}".formatted(TODAY)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("note"));
        liftJson(owner, ban, 5, "{\"liftedOn\":\"%s\",\"note\":\"Court stay\"}".formatted(TODAY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(URL + "/" + ban + "/lift").contentType(MediaType.APPLICATION_JSON)
                .content("{\"liftedOn\":\"%s\",\"note\":\"Court stay\"}".formatted(TODAY)), owner)
                .andExpect(status().isPreconditionRequired());
        liftJson(owner, ban, 0, "{\"liftedOn\":\"%s\",\"note\":\"  Entered   in error \"}".formatted(TODAY))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("LIFTED")).andExpect(jsonPath("$.liftedOn").value(TODAY.toString()))
                .andExpect(jsonPath("$.liftedNote").value("Entered in error"));
        liftJson(owner, ban, 1, "{\"liftedOn\":\"%s\",\"note\":\"Again\"}".formatted(TODAY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_ALREADY_LIFTED"));
        call(get(URL + "/check?itemId=" + syrup), owner).andExpect(jsonPath("$.matches.length()").value(0))
                .andExpect(jsonPath("$.blocked").value(false));
        postJson(owner, entry("BANNED", "Test Fixed Combo", syrup, null, "GSR 1(E)", TODAY.minusDays(30)))
                .andExpect(status().isCreated());

        // Every write is audited: 3 recorded + 1 lifted (the re-entry is a 4th write, a CREATE).
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BANNED_DRUG'")).isEqualTo(4);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BANNED_DRUG' and action = 'UPDATE'"))
                .isEqualTo(1);
    }

    @Test
    void searchFiltersAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bandlist", "items-terms");
        UUID syrup = item(owner, "Test Cough Syrup");
        UUID tablet = item(owner, "Test Pain Tablet");
        UUID a = id(postJson(owner, entry("BANNED", "Alpha combo", syrup, null, "GSR 10(E)", TODAY.minusDays(40)))
                .andExpect(status().isCreated()));
        postJson(owner, entry("RECALLED", "Beta recall", tablet, "LOT-9", "FDA-77", TODAY.minusDays(20)))
                .andExpect(status().isCreated());
        postJson(owner, entry("BANNED", "Gamma", null, null, "GSR 12(E)", TODAY.minusDays(10)))
                .andExpect(status().isCreated());
        liftJson(owner, a, 0, "{\"liftedOn\":\"%s\",\"note\":\"Stayed\"}".formatted(TODAY.minusDays(1))).andExpect(status().isOk());

        // Default: active only. ALL adds the lifted one; LIFTED shows just it.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?status=all"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary.lifted").value(1));
        call(get(URL + "?status=LIFTED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Alpha combo"));
        call(get(URL + "?status=nope"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_STATUS_INVALID"));
        call(get(URL + "?kind=recalled&status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?kind=nope"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_KIND_INVALID"));
        // Search: title, reference, batch and medicine name; wildcards are literal; 2+ characters.
        call(get(URL + "?status=ALL&q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=ALL&q=GSR 12"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=ALL&q=lot-9"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=ALL&q=pain tab"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=ALL&q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_SEARCH_TOO_SHORT"));
        // Linked medicine and notice date range.
        call(get(URL + "?status=ALL&itemId=" + syrup), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=ALL&from=" + TODAY.minusDays(25) + "&to=" + TODAY.minusDays(5)), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?from=" + TODAY + "&to=" + TODAY.minusDays(1)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_DATE_RANGE_INVALID"));
        // Paging.
        call(get(URL + "?size=1&page=1&status=ALL"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "?page=2147483647&size=100"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void idempotencyKeyReturnsTheFirstEntry() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bandidem", "items-terms");
        UUID key = UUID.randomUUID();
        String body = entry("BANNED", "Test Keyed", null, null, "GSR 5(E)", TODAY);
        UUID first = id(call(post(URL).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body),
                owner).andExpect(status().isCreated()));
        call(post(URL).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(first.toString()));
        call(post(URL).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content(entry("BANNED", "Another", null, null, "GSR 6(E)", TODAY)), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(1));
    }

    /** A double click or a retry that overtakes the first request: both wait their turn, one entry is made. */
    @Test
    void theSameRequestTwiceAtOnceMakesOneEntry() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bandtwice", "items-terms");
        UUID key = UUID.randomUUID();
        String body = entry("BANNED", "Test Twice", null, null, "GSR 20(E)", TODAY);
        List<Integer> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> sent = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                sent.add(pool.submit(() -> call(post(URL).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body), owner).andReturn().getResponse().getStatus()));
            }
            for (Future<Integer> f : sent) {
                answers.add(f.get(60, TimeUnit.SECONDS));
            }
        }
        assertThat(answers).containsExactlyInAnyOrder(201, 200, 200, 200);
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void theDatabaseHoldsTheRulesToo() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "banddb", "items-terms");
        UUID id = id(postJson(owner, entry("RECALLED", "Test Db", null, "B1", "GSR 7(E)", TODAY.minusDays(3)))
                .andExpect(status().isCreated()));
        for (String sql : new String[] {
                "update compliance_banned_drug set kind = 'OTHER' where id = ?",
                "update compliance_banned_drug set status = 'LIFTED' where id = ?", // lifted needs a lifted_on
                "update compliance_banned_drug set lifted_on = current_date where id = ?", // a date needs LIFTED
                "update compliance_banned_drug set status = 'LIFTED', lifted_on = notified_on - 1 where id = ?",
                "update compliance_banned_drug set kind = 'BANNED' where id = ?", // a batch is for recalls only
                "update compliance_banned_drug set title = '  ' where id = ?",
                "update compliance_banned_drug set reference_no = 'a' || chr(10) where id = ?",
                "update compliance_banned_drug set item_id = gen_random_uuid() where id = ?" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                    () -> jdbc.update(sql, id))).as(sql).isInstanceOf(Exception.class);
        }
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bandsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bandsb", "items-terms");
        UUID itemA = item(a, "Test A Medicine");
        UUID idA = id(postJson(a, entry("BANNED", "Test Shared Name", itemA, null, "GSR 8(E)", TODAY))
                .andExpect(status().isCreated()));

        // Another business sees none of it on any path, and may record the same notice itself.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.activeBanned").value(0));
        call(get(URL + "?q=shared"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?itemId=" + itemA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + idA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_NOT_FOUND"));
        call(get(URL + "/check?itemId=" + itemA), b).andExpect(jsonPath("$.blocked").value(false))
                .andExpect(jsonPath("$.matches.length()").value(0));
        liftJson(b, idA, 0, "{\"liftedOn\":\"%s\",\"note\":\"Taken over\"}".formatted(TODAY)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_NOT_FOUND"));
        // Linking another business's medicine is "not found" too.
        postJson(b, entry("BANNED", "Test Cross", itemA, null, "GSR 9(E)", TODAY)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_ITEM_NOT_FOUND"));
        postJson(b, entry("BANNED", "Test Shared Name", null, null, "GSR 8(E)", TODAY)).andExpect(status().isCreated());
        call(get(URL + "/" + idA), a).andExpect(status().isOk());

        String pharmacist = staffBearer(a, "PHARMACIST");
        mvc.perform(post(URL).header("Authorization", pharmacist).contentType(MediaType.APPLICATION_JSON)
                .content(entry("BANNED", "Test By Pharmacist", null, null, "GSR 11(E)", TODAY))).andExpect(status().isCreated());
        mvc.perform(get(URL).header("Authorization", pharmacist)).andExpect(status().isOk());
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/" + idA).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/check?itemId=" + itemA).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(entry("BANNED", "Test No", null, null, "GSR 13(E)", TODAY))).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/" + idA + "/lift").header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"liftedOn\":\"%s\",\"note\":\"No way\"}".formatted(TODAY))).andExpect(status().isForbidden());
        }
        // Not signed in.
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/check?itemId=" + itemA)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/" + idA)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(entry("BANNED", "Test Anon", null, null, "GSR 14(E)", TODAY))).andExpect(status().isUnauthorized());
        mvc.perform(post(URL + "/" + idA + "/lift").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"liftedOn\":\"%s\",\"note\":\"Anon\"}".formatted(TODAY))).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    @Test
    void officialListIsMatchedBySaltsAndEachMatchIsDecided() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "banlist", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "banlisttwo", "items-terms");
        UUID same = composed(owner, "Test Combi A", "Testsalt B12 (30mg) + Examplol (500mg/5ml)");
        UUID reordered = composed(owner, "Test Combi B", "EXAMPLOL IP 125 mg and testsalt b12 1.5 mcg");
        composed(owner, "Test Single", "Examplol (500mg)");
        UUID foreign = composed(other, "Other Combi", "Examplol + Testsalt B12");
        UUID notice = UUID.randomUUID();
        admin.jdbc().update("insert into ref_banned_drug (id, title, composition, salt_key, reference_no, notified_on) values ('" + notice
                + "', 'Test FDC', 'Examplol + Testsalt B12', drug_salt_key('Examplol + Testsalt B12'), 'TEST S.O. 1(E)', '2024-08-02')");
        admin.jdbc().update("update reference_dataset set loaded_at = now(), source_date = '2024-08-02', row_count = 1 where code = 'BANNED_DRUG'");

        call(get("/api/v1/compliance/banned-drugs/matches"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.listLoaded").value(true)).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].itemId").value(same.toString()))
                .andExpect(jsonPath("$.items[1].itemId").value(reordered.toString()));
        // A match blocks nothing until someone decides.
        call(get(URL + "/check?itemId=" + same), owner).andExpect(jsonPath("$.blocked").value(false));

        // One notice, two medicines: both can be recorded, each once.
        postJson(owner, entry("BANNED", "Test FDC", same, null, "TEST S.O. 1(E)", TODAY.minusDays(9))).andExpect(status().isCreated());
        postJson(owner, entry("BANNED", "Test FDC", same, null, "TEST S.O. 1(E)", TODAY.minusDays(9))).andExpect(status().isConflict());
        call(get(URL + "/check?itemId=" + same), owner).andExpect(jsonPath("$.blocked").value(true));
        call(get(URL + "/matches"), owner).andExpect(jsonPath("$.total").value(1));

        dismiss(owner, notice, reordered, "x").andExpect(status().isBadRequest());
        // Another business's medicine is not a match of this one, and theirs is untouched.
        dismiss(owner, notice, foreign, "Not the same").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BANNED_MATCH_NOT_FOUND"));
        dismiss(owner, notice, reordered, "Strength is allowed").andExpect(status().isNoContent());
        dismiss(owner, notice, reordered, "Strength is allowed").andExpect(status().isNotFound());
        call(get(URL + "/matches"), owner).andExpect(jsonPath("$.total").value(0));
        call(get(URL + "/matches"), other).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(foreign.toString()));
        String cashier = staffBearer(owner, "CASHIER");
        mvc.perform(get(URL + "/matches").header("Authorization", cashier)).andExpect(status().isForbidden());
    }

    /** The seeded list is the file in contracts, row for row, and is compared by drug, not by salt form or spelling. */
    @Test
    void theOfficialListShipsLoadedAndMatchesTheWayMedicinesAreTyped() throws Exception {
        BannedDrugFile.Result file;
        try (var csv = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("../../contracts/reference-data/section-26a-notices.csv"))) {
            file = BannedDrugFile.parse(new CsvReader(csv), LocalDate.of(2026, 12, 30));
        }
        assertThat(file.report().rowsSkipped()).isZero();
        // Another test may have added its own TEST notice.
        List<String> seeded = admin.jdbc().query("select id, title, composition, reference_no, notified_on from ref_banned_drug where reference_no not like 'TEST%'",
                (rs, n) -> rs.getString(1) + "|" + rs.getString(2) + "|" + rs.getString(3) + "|" + rs.getString(4) + "|" + rs.getString(5));
        assertThat(seeded).hasSizeGreaterThan(600).containsExactlyInAnyOrderElementsOf(file.rows().stream()
                .map(r -> r.id() + "|" + r.title() + "|" + r.composition() + "|" + r.referenceNo() + "|" + r.notifiedOn()).toList());

        for (String[] same : new String[][] {
                { "Cetirizine HCl + Paracetamol + Phenylephrine HCl", "Paracetamol IP 325mg + Phenylephrine Hydrochloride 5 mg + Cetirizine 5mg" },
                { "Diclofenac Potassium + Acetaminophen", "diclofenac sodium and paracetamol" },
                { "Amoxycillin Trihydrate + Potassium Clavulanate", "Amoxicillin (500mg) + Clavulanic Acid (125mg)" },
                { "Vitamin B6 + Guaiphenesin", "Pyridoxine Hydrochloride + Guaifenesin" } }) {
            assertThat(key(same[0])).as(same[0]).isEqualTo(key(same[1]));
        }
        assertThat(key("Zinc Sulphate")).isNotEqualTo(key("Zinc Gluconate"));
        assertThat(key("Sodium Citrate")).isNotEqualTo(key("Sodium Chloride"));
        assertThat(key("Cilnidipine + Metoprolol Succinate")).isNotEqualTo(key("Cilnidipine + Metoprolol Succinate + Metoprolol Tartrate"));

        SignedUp owner = CrossTenantSupport.signUp(mvc, "banseed", "items-terms");
        UUID banned = composed(owner, "Test Cold Tablet", "Paracetamol 325mg + Phenylephrine 5mg + Cetirizine 5mg");
        composed(owner, "Test Plain", "Paracetamol 650mg");
        call(get(URL + "/matches"), owner).andExpect(jsonPath("$.listLoaded").value(true)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(banned.toString()))
                .andExpect(jsonPath("$.items[0].referenceNo").value("S.O. 3385(E)"));
        call(get(URL + "/check?itemId=" + banned), owner).andExpect(jsonPath("$.blocked").value(false));
    }

    private String key(String composition) {
        return admin.jdbc().queryForObject("select drug_salt_key(?)", String.class, composition);
    }

    private ResultActions dismiss(SignedUp who, UUID notice, UUID item, String note) throws Exception {
        return call(post("/api/v1/compliance/banned-drugs/matches/dismiss").contentType(MediaType.APPLICATION_JSON)
                .content("{\"noticeId\":\"%s\",\"itemId\":\"%s\",\"note\":\"%s\"}".formatted(notice, item, note)), who);
    }

    private UUID composed(SignedUp who, String name, String composition) {
        UUID id = item(who, name);
        TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.update("update item set composition = ? where id = ?", composition, id));
        return id;
    }

    private static String entry(String kind, String title, UUID itemId, String batchNo, String ref, LocalDate notified) {
        return "{\"kind\":\"%s\",\"title\":\"%s\",%s%s\"referenceNo\":\"%s\",\"notifiedOn\":\"%s\"}".formatted(kind, title,
                itemId == null ? "" : "\"itemId\":\"" + itemId + "\",", batchNo == null ? "" : "\"batchNo\":\"" + batchNo + "\",",
                ref, notified);
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, true, now(), now())""",
                id, who.tenantId(), name));
        return id;
    }

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions liftJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(post(URL + "/" + id + "/lift").header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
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
