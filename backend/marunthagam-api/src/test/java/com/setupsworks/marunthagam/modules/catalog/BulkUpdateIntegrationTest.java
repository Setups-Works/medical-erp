package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.json.JsonMapper;

/**
 * Master bulk update (/masters/bulk-update, PLT-25) on PostgreSQL 17: preview, immediate and approved changes,
 * maker-checker, every refusal, the audit entries, permissions, cross-tenant isolation and the table's constraints.
 * The limits are lowered with properties (threshold 3, at most 40 medicines, batches of 2, sample of 2) so the large
 * and too-many paths need only a few rows. Medicines are inserted directly; synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=bulk-terms",
        "meno.catalog.bulk-update.approval-threshold=3",
        "meno.catalog.bulk-update.max-rows=40",
        "meno.catalog.bulk-update.batch-size=2",
        "meno.catalog.bulk-update.sample-size=2"
})
@AutoConfigureMockMvc
class BulkUpdateIntegrationTest {

    private static final String URL = "/api/v1/bulk-updates";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper json;

    @MockitoBean
    EmailSender emailSender;

    // ---------------------------------------------------------------- preview

    @Test
    void previewCountsWhatWouldChangeAndWritesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkpreview", "bulk-terms");
        UUID alpha = item(owner, "Alpha Tablet", "Tablet", "3004", null, true);   // already has it
        UUID beta = item(owner, "Beta Tablet", "Tablet", "3005", null, true);
        UUID gamma = item(owner, "Gamma Tablet", "Tablet", null, null, true);
        item(owner, "Delta Syrup", "Syrup", "3005", null, true);                 // other dosage form
        item(owner, "Epsilon Tablet", "Tablet", "3005", null, false);            // inactive: not matched by default

        send(owner, URL + "/preview", body("Tablet", Map.of("hsnCode", "3004"), null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2))
                .andExpect(jsonPath("$.unchangedCount").value(1))
                .andExpect(jsonPath("$.approvalRequired").value(false))
                .andExpect(jsonPath("$.threshold").value(3))
                .andExpect(jsonPath("$.maxRows").value(40))
                // Sample: only rows that would change, by name, with the requested fields before and after.
                .andExpect(jsonPath("$.sample.length()").value(2))
                .andExpect(jsonPath("$.sample[0].id").value(beta.toString()))
                .andExpect(jsonPath("$.sample[0].name").value("Beta Tablet"))
                .andExpect(jsonPath("$.sample[0].before.hsnCode").value("3005"))
                .andExpect(jsonPath("$.sample[0].after.hsnCode").value("3004"))
                .andExpect(jsonPath("$.sample[1].id").value(gamma.toString()))
                .andExpect(jsonPath("$.sample[1].before.hsnCode").doesNotExist());

        // A status of ALL also matches the inactive one; the threshold is crossed with 4 changing rows.
        Map<String, Object> all = body("Tablet", Map.of("hsnCode", "3004"), null);
        filterOf(all).put("status", "ALL");
        send(owner, URL + "/preview", all).andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(3))
                .andExpect(jsonPath("$.approvalRequired").value(false));
        item(owner, "Zeta Tablet", "Tablet", null, null, true);
        send(owner, URL + "/preview", all).andExpect(jsonPath("$.affectedCount").value(4))
                .andExpect(jsonPath("$.approvalRequired").value(true));

        // The preview wrote nothing: versions, audit and jobs are untouched.
        assertThat(longOf(owner, "select count(*) from item where version <> 0")).isZero();
        assertThat(longOf(owner, "select count(*) from audit_log")).isZero();
        assertThat(longOf(owner, "select count(*) from bulk_update_job")).isZero();
        assertThat(alpha).isNotNull();
    }

    @Test
    void previewUsesTheMedicineListsFilters() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkfilter", "bulk-terms");
        UUID alphaMaker = manufacturer(owner, "Alpha Remedies Ltd");
        UUID other = manufacturer(owner, "Other Labs Pvt Ltd");
        item(owner, "Paracip 650 Tablet", "Tablet", null, alphaMaker, true, "H");
        item(owner, "Paracip Syrup", "Syrup", null, alphaMaker, true, "OTC");
        item(owner, "Cetrizine Tablet", "Tablet", null, other, true, null);

        send(owner, URL + "/preview", filtered(Map.of("manufacturerId", alphaMaker.toString()), "3004"))
                .andExpect(jsonPath("$.affectedCount").value(2));
        send(owner, URL + "/preview", filtered(Map.of("q", "paracip", "schedule", "h"), "3004"))
                .andExpect(jsonPath("$.affectedCount").value(1));
        send(owner, URL + "/preview", filtered(Map.of("schedule", "NONE"), "3004"))
                .andExpect(jsonPath("$.affectedCount").value(1))
                .andExpect(jsonPath("$.sample[0].name").value("Cetrizine Tablet"));

        // The list's own refusals.
        send(owner, URL + "/preview", filtered(Map.of("q", "a"), "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));
        send(owner, URL + "/preview", filtered(Map.of("schedule", "Q"), "3004")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_UNKNOWN"));
    }

    // ---------------------------------------------------------------- small job: applied at once

    @Test
    void smallJobIsAppliedAtOnceWithOneAuditEntryPerMedicine() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkapply", "bulk-terms");
        UUID a = item(owner, "A Tablet", "Tablet", "3005", null, true);
        UUID b = item(owner, "B Tablet", "Tablet", "3004", null, true);   // already has it: untouched
        UUID c = item(owner, "C Tablet", "Tablet", null, null, true);
        UUID d = item(owner, "D Tablet", "Tablet", "3006", null, true);
        UUID syrup = item(owner, "E Syrup", "Syrup", "3005", null, true);

        // Brand is set together with HSN; B only needs its brand, so it changes too (3 changing: A, C, D + B = 4).
        // Keep the job at the threshold (3) by also giving B the new brand beforehand.
        setColumn(owner, b, "brand", "Zen");
        String response = send(owner, URL, create("Tablet", Map.of("hsnCode", "3004", "brand", "Zen"), 3))
                .andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.number").value("BU-000001"))
                .andExpect(jsonPath("$.jobNumber").value(1))
                .andExpect(jsonPath("$.entity").value("ITEM"))
                .andExpect(jsonPath("$.affectedCount").value(3))
                .andExpect(jsonPath("$.changes.hsnCode").value("3004"))
                .andExpect(jsonPath("$.changes.brand").value("Zen"))
                .andExpect(jsonPath("$.filter.dosageForm").value("Tablet"))
                .andExpect(jsonPath("$.filter.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdBy").value(owner.userId().toString()))
                .andExpect(jsonPath("$.createdByName").value("Owner bulkapply"))
                .andExpect(jsonPath("$.appliedAt").exists())
                .andExpect(jsonPath("$.approvedBy").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String jobId = JsonPath.read(response, "$.id");

        // Changed medicines: new values and a new version; the unchanged and the other form are untouched.
        for (UUID id : List.of(a, c, d)) {
            assertThat(row(owner, id, "hsn_code")).isEqualTo("3004");
            assertThat(row(owner, id, "brand")).isEqualTo("Zen");
            assertThat(row(owner, id, "version")).isEqualTo("1");
            assertThat(row(owner, id, "updated_by")).isEqualTo(owner.userId().toString());
        }
        assertThat(row(owner, b, "version")).isEqualTo("0");
        assertThat(row(owner, syrup, "version")).isEqualTo("0");
        assertThat(row(owner, syrup, "hsn_code")).isEqualTo("3005");

        // One audit entry per changed medicine with only the changed fields, plus the job's own entry.
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'UPDATE'"))
                .isEqualTo(3);
        Map<String, Object> entryA = audit(owner, "ITEM", a);
        assertThat((String) entryA.get("summary")).startsWith("Bulk update BU-000001 changed HSN code, Brand of A Tablet");
        assertThat((String) entryA.get("before")).contains("\"hsnCode\": \"3005\"").contains("\"brand\": null");
        assertThat((String) entryA.get("after")).contains("\"hsnCode\": \"3004\"").contains("\"brand\": \"Zen\"")
                .doesNotContain("name");
        assertThat((String) audit(owner, "ITEM", d).get("before")).contains("3006");
        Map<String, Object> jobEntry = audit(owner, "BULK_UPDATE_JOB", UUID.fromString(jobId));
        assertThat(jobEntry.get("action")).isEqualTo("CREATE");
        assertThat((String) jobEntry.get("summary")).contains("BU-000001").contains("3 medicines");

        // The medicine's own history shows it (Medicine details).
        call(get("/api/v1/items/" + a + "/history"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].summary").value(org.hamcrest.Matchers.containsString("BU-000001")));

        // Read it back; the second job gets the next number.
        call(get(URL + "/" + jobId), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.status").value("APPLIED"));
        send(owner, URL, create("Tablet", Map.of("dosageForm", "Capsule"), 4)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value("BU-000002")).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        call(get(URL), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].number").value("BU-000002"))
                .andExpect(jsonPath("$.items[1].number").value("BU-000001"));
        call(get(URL + "?status=APPLIED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=NOPE"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void clearingAFieldAndTheNewValueIsTrimmed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkclear", "bulk-terms");
        UUID a = item(owner, "A Tablet", "Tablet", "3004", null, true);
        item(owner, "B Tablet", "Tablet", "3004", null, true);

        Map<String, Object> clear = create("Tablet", new LinkedHashMap<>(), 2);
        ((Map<String, Object>) clear.get("changes")).put("hsnCode", null);
        send(owner, URL, clear).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.changes.hsnCode").value((Object) null));
        assertThat(row(owner, a, "hsn_code")).isNull();

        send(owner, URL, create("Tablet", Map.of("brand", "  Acme  "), 2)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.changes.brand").value("Acme"));
        assertThat(row(owner, a, "brand")).isEqualTo("Acme");
    }

    // ---------------------------------------------------------------- large job: approval

    @Test
    void categoryAndMaximumDiscountChangeInBulk() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkcategory", "bulk-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "bulkcategory-two", "bulk-terms");
        List<UUID> ids = items(owner, 2);
        items(other, 1);
        UUID parent = category(owner, null, "Heart care");
        UUID child = category(owner, parent, "Statins");

        send(owner, URL + "/preview", body("Tablet", Map.of("category", "heart care > statins", "maxDiscountPct", "12.50"), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.affectedCount").value(2))
                .andExpect(jsonPath("$.sample[0].after.category").value("Heart care > Statins"))
                .andExpect(jsonPath("$.sample[0].after.maxDiscountPct").value("12.5"));
        send(owner, URL, create("Tablet", Map.of("category", "heart care > statins", "maxDiscountPct", "12.50"), 2))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("APPLIED"));
        assertThat(row(owner, ids.get(0), "category_id")).isEqualTo(child.toString());
        assertThat(row(owner, ids.get(1), "max_discount_pct")).isEqualTo("12.50");
        assertThat(audit(owner, "ITEM", ids.get(0), "UPDATE").get("after").toString()).contains("Heart care > Statins", "12.5");

        // The same again changes nothing; a new value shows the old one; blank clears.
        send(owner, URL + "/preview", body("Tablet", Map.of("category", "Heart care > Statins", "maxDiscountPct", "12.5"), null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("BULK_NOTHING_TO_CHANGE"));
        send(owner, URL + "/preview", body("Tablet", Map.of("category", "Heart care"), null))
                .andExpect(jsonPath("$.sample[0].before.category").value("Heart care > Statins"));
        send(owner, URL, create("Tablet", Map.of("category", ""), 2)).andExpect(status().isCreated());
        assertThat(row(owner, ids.get(0), "category_id")).isNull();

        // Another business's category, a number that is no percentage, and a usual discount above the new maximum.
        send(other, URL + "/preview", body("Tablet", Map.of("category", "Heart care"), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NOT_FOUND"));
        for (String bad : List.of("101", "-1", "5.123", "ten")) {
            send(owner, URL + "/preview", body("Tablet", Map.of("maxDiscountPct", bad), null)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("changes.maxDiscountPct"));
        }
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set sale_discount_pct = 8 where id = ?", ids.get(0)));
        send(owner, URL + "/preview", body("Tablet", Map.of("maxDiscountPct", "5"), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_DISCOUNT_ORDER_INVALID"));
    }

    @Test
    void largeJobWaitsAndADifferentOwnerApprovesIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkapprove", "bulk-terms");
        List<UUID> ids = items(owner, 5);
        String second = staffBearer(owner, "OWNER");

        String created = send(owner, URL, create("Tablet", Map.of("hsnCode", "3004"), 5)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.affectedCount").value(5))
                .andExpect(jsonPath("$.appliedAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        // Nothing changed yet and no item audit entries.
        for (UUID item : ids) {
            assertThat(row(owner, item, "hsn_code")).isNull();
            assertThat(row(owner, item, "version")).isEqualTo("0");
        }
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'ITEM'")).isZero();

        // The maker may not decide their own job, however they ask.
        approve(owner.bearer(), id, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_SELF_APPROVAL_NOT_ALLOWED"));
        reject(owner.bearer(), id, 0, null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_SELF_APPROVAL_NOT_ALLOWED"));

        // If-Match: required, readable, and the current version.
        mvc.perform(post(URL + "/" + id + "/approve").header("Authorization", second))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        mvc.perform(post(URL + "/" + id + "/approve").header("Authorization", second).header("If-Match", "abc"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_IF_MATCH_INVALID"));
        approve(second, id, 9).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        assertThat(row(owner, ids.get(0), "hsn_code")).isNull();

        approve(second, id, 0).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.approvedAt").exists())
                .andExpect(jsonPath("$.approvedByName").value("Staff OWNER"))
                .andExpect(jsonPath("$.appliedAt").exists());
        for (UUID item : ids) {
            assertThat(row(owner, item, "hsn_code")).isEqualTo("3004");
            assertThat(row(owner, item, "version")).isEqualTo("1");
        }
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'UPDATE'"))
                .isEqualTo(5);
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'BULK_UPDATE_JOB' and action = 'APPROVE'"))
                .isEqualTo(1);
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'BULK_UPDATE_JOB' and action = 'CREATE'"))
                .isEqualTo(1);
        assertThat(rowJob(owner, id, "approved_by")).isNotNull().isNotEqualTo(owner.userId().toString());

        // Decided jobs are final: the same approval again is refused, even with the current version.
        approve(second, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BULK_JOB_NOT_PENDING"));
        reject(second, id, 1, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_JOB_NOT_PENDING"));
    }

    @Test
    void rejectingLeavesTheMedicinesAlone() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkreject", "bulk-terms");
        List<UUID> ids = items(owner, 4);
        String second = staffBearer(owner, "OWNER");
        String id = JsonPath.read(send(owner, URL, create("Tablet", Map.of("brand", "Zen"), 4))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL")).andReturn().getResponse()
                .getContentAsString(), "$.id");

        reject(second, id, 0, "x".repeat(201)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        reject(second, id, 0, "Wrong brand").andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("Wrong brand"))
                .andExpect(jsonPath("$.rejectedByName").value("Staff OWNER"))
                .andExpect(jsonPath("$.rejectedAt").exists())
                .andExpect(jsonPath("$.appliedAt").doesNotExist());
        for (UUID item : ids) {
            assertThat(row(owner, item, "brand")).isNull();
            assertThat(row(owner, item, "version")).isEqualTo("0");
        }
        assertThat(longOf(owner, "select count(*) from audit_log where entity_type = 'ITEM'")).isZero();
        Map<String, Object> entry = audit(owner, "BULK_UPDATE_JOB", UUID.fromString(id), "REJECT");
        assertThat((String) entry.get("after")).contains("REJECTED").contains("Wrong brand");

        // A reason is optional, and a rejected job can't be approved.
        String id2 = JsonPath.read(send(owner, URL, create("Tablet", Map.of("brand", "Zen"), 4)).andReturn()
                .getResponse().getContentAsString(), "$.id");
        mvc.perform(post(URL + "/" + id2 + "/reject").header("Authorization", second).header("If-Match", "\"0\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rejectReason").doesNotExist());
        approve(second, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BULK_JOB_NOT_PENDING"));
    }

    // ---------------------------------------------------------------- the selection moved

    @Test
    void aSelectionThatChangedIsRefusedAndNothingIsWritten() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkchanged", "bulk-terms");
        List<UUID> ids = items(owner, 2);

        // The preview said 2; a medicine was added since.
        item(owner, "Late Tablet", "Tablet", null, null, true);
        send(owner, URL, create("Tablet", Map.of("hsnCode", "3004"), 2)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_SELECTION_CHANGED"))
                .andExpect(jsonPath("$.detail").value("The selection changed, preview again."));
        assertThat(longOf(owner, "select count(*) from item where version <> 0")).isZero();
        assertThat(longOf(owner, "select count(*) from bulk_update_job")).isZero();
        assertThat(longOf(owner, "select count(*) from audit_log")).isZero();
        assertThat(ids).hasSize(2);

        // A waiting job whose selection moved before approval: 409, it stays waiting and can be rejected.
        SignedUp owner2 = CrossTenantSupport.signUp(mvc, "bulkchanged2", "bulk-terms");
        items(owner2, 4);
        String second = staffBearer(owner2, "OWNER");
        String id = JsonPath.read(send(owner2, URL, create("Tablet", Map.of("hsnCode", "3004"), 4)).andReturn()
                .getResponse().getContentAsString(), "$.id");
        item(owner2, "Late Tablet", "Tablet", null, null, true);
        approve(second, id, 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BULK_SELECTION_CHANGED"));
        call(get(URL + "/" + id), owner2).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(longOf(owner2, "select count(*) from item where version <> 0")).isZero();
        reject(second, id, 0, "Selection changed").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- refusals

    @Test
    void refusesWhatCannotBeDone() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkrefuse", "bulk-terms");
        List<UUID> ids = items(owner, 2);

        // Nothing matches / everything already has the value.
        send(owner, URL + "/preview", body("Ointment", Map.of("hsnCode", "3004"), null)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_NOTHING_TO_CHANGE"));
        for (UUID id : ids) {
            setColumn(owner, id, "hsn_code", "3004");
        }
        send(owner, URL + "/preview", body("Tablet", Map.of("hsnCode", "3004"), null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("BULK_NOTHING_TO_CHANGE"));
        send(owner, URL, create("Tablet", Map.of("hsnCode", "3004"), 2)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_NOTHING_TO_CHANGE"));

        // Fields outside the allow-list, and an entity that isn't built.
        for (String field : List.of("schedule", "rxRequired", "manufacturerName", "name", "code", "active", "rack")) {
            send(owner, URL + "/preview", body("Tablet", Map.of(field, "x"), null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("BULK_FIELD_NOT_ALLOWED"));
        }
        Map<String, Object> party = body("Tablet", Map.of("hsnCode", "3005"), null);
        party.put("entity", "PARTY");
        send(owner, URL + "/preview", party).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_ENTITY_NOT_SUPPORTED"));

        // Values the Edit medicine form would refuse: errors[] per field.
        send(owner, URL + "/preview", body("Tablet", Map.of("hsnCode", "12345", "brand", "x".repeat(121)), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'changes.hsnCode')].message")
                        .value("HSN codes have 4, 6 or 8 digits."))
                .andExpect(jsonPath("$.errors[?(@.field == 'changes.brand')]").exists());
        send(owner, URL + "/preview", body("Tablet", Map.of("dosageForm", "Tab\u0007"), null))
                .andExpect(status().isBadRequest());
        send(owner, URL + "/preview", body("Tablet", Map.of(), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        send(owner, URL, create("Tablet", Map.of("hsnCode", "3005"), 0)).andExpect(status().isBadRequest());
        Map<String, Object> noCount = create("Tablet", Map.of("hsnCode", "3005"), 1);
        noCount.remove("expectedCount");
        send(owner, URL, noCount).andExpect(status().isBadRequest());
    }

    @Test
    void refusesMoreThanTheHardCap() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkcap", "bulk-terms");
        items(owner, 41);
        send(owner, URL + "/preview", body("Tablet", Map.of("hsnCode", "3004"), null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("BULK_TOO_MANY"))
                .andExpect(jsonPath("$.detail").value("More than 40 medicines match. Narrow the filter."));
        send(owner, URL, create("Tablet", Map.of("hsnCode", "3004"), 41)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_TOO_MANY"));
        // Narrowed by search, it is fine (a big job above the threshold waits).
        Map<String, Object> narrow = create("Tablet", Map.of("hsnCode", "3004"), 10);
        filterOf(narrow).put("q", "Item 0");
        send(owner, URL, narrow).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    // ---------------------------------------------------------------- isolation and permissions

    @Test
    void anotherTenantSeesNeitherTheJobsNorTheMedicines() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bulkcrossa", "bulk-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bulkcrossb", "bulk-terms");
        List<UUID> aItems = items(a, 4);
        List<UUID> bItems = items(b, 4);   // same names and attributes as tenant A's
        String id = JsonPath.read(send(a, URL, create("Tablet", Map.of("hsnCode", "3004"), 4)).andReturn()
                .getResponse().getContentAsString(), "$.id");

        // B can't read, list, approve or reject A's job (404, as if it didn't exist).
        call(get(URL + "/" + id), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BULK_JOB_NOT_FOUND"));
        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        approve(b.bearer(), id, 0).andExpect(status().isNotFound());
        reject(b.bearer(), id, 0, null).andExpect(status().isNotFound());

        // B's own change touches B's medicines only; A's waiting job is still waiting.
        send(b, URL, create("Tablet", Map.of("brand", "Zen"), 4)).andExpect(status().isCreated());
        call(get(URL + "/" + id), a).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        // A applies a change; B's medicines keep their values even though they match the same filter.
        String secondOwnerOfA = staffBearer(a, "OWNER");
        approve(secondOwnerOfA, id, 0).andExpect(status().isOk());
        for (UUID item : aItems) {
            assertThat(row(a, item, "hsn_code")).isEqualTo("3004");
        }
        for (UUID item : bItems) {
            assertThat(row(b, item, "hsn_code")).isNull();
            assertThat(row(b, item, "version")).isEqualTo("0");
        }
        // Another tenant's filter value (a manufacturer id of A) matches nothing of B.
        Map<String, Object> other = body("Tablet", Map.of("hsnCode", "3005"), null);
        filterOf(other).put("manufacturerId", Uuids.v7().toString());
        send(b, URL + "/preview", other).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BULK_NOTHING_TO_CHANGE"));
    }

    @Test
    void permissionsDecideWhoMayStartAndWhoMayApprove() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkperm", "bulk-terms");
        items(owner, 4);

        // No token: 401.
        mvc.perform(post(URL + "/preview").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body("Tablet", Map.of("hsnCode", "3004"), null))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        // People without catalog.bulk.update: 403 on every endpoint.
        String id = JsonPath.read(send(owner, URL, create("Tablet", Map.of("hsnCode", "3004"), 4)).andReturn()
                .getResponse().getContentAsString(), "$.id");
        for (String role : List.of("BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT")) {
            String bearer = staffBearer(owner, role);
            mvc.perform(post(URL + "/preview").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body("Tablet", Map.of("hsnCode", "3005"), null))))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(create("Tablet", Map.of("hsnCode", "3005"), 4))))
                    .andExpect(status().isForbidden());
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            approve(bearer, id, 0).andExpect(status().isForbidden());
            reject(bearer, id, 0, null).andExpect(status().isForbidden());
        }

        // An inventory manager may preview, start, list and read, but not approve or reject.
        String inventory = staffBearer(owner, "INVENTORY_MANAGER");
        mvc.perform(post(URL + "/preview").header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body("Tablet", Map.of("hsnCode", "3005"), null))))
                .andExpect(status().isOk());
        String imJob = JsonPath.read(mvc.perform(post(URL).header("Authorization", inventory)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(create("Tablet", Map.of("hsnCode", "3005"), 4))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get(URL + "/" + imJob).header("Authorization", inventory)).andExpect(status().isOk());
        mvc.perform(get(URL).header("Authorization", inventory)).andExpect(status().isOk());
        approve(inventory, id, 0).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        reject(inventory, id, 0, null).andExpect(status().isForbidden());

        // An owner approves the inventory manager's job (a different person), and not their own.
        approve(owner.bearer(), imJob, 0).andExpect(status().isOk());
        approve(inventory, id, 0).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- the table's own constraints

    @Test
    void theTableRefusesWhatTheServiceNeverWrites() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bulkdb", "bulk-terms");
        UUID other = Uuids.v7();
        String changes = "{\"hsnCode\":\"3004\"}";

        // Valid rows: an applied one without an approver, a rejected one with its rejecter and reason.
        insertJob(owner, 1, "APPLIED", changes, 1, null, null, null, true);
        insertJob(owner, 2, "REJECTED", changes, 1, null, other, "why", true);
        assertThat(longOf(owner, "select count(*) from bulk_update_job")).isEqualTo(2);

        insertJob(owner, 3, "BOGUS", changes, 1, null, null, null, false);                  // status list
        insertJob(owner, 4, "APPLIED", "{}", 1, null, null, null, false);                   // changes not empty
        insertJob(owner, 5, "APPLIED", "[]", 1, null, null, null, false);                   // changes an object
        insertJob(owner, 6, "APPLIED", changes, 0, null, null, null, false);                // count above zero
        insertJob(owner, 0, "APPLIED", changes, 1, null, null, null, false);                // number above zero
        insertJob(owner, 1, "APPLIED", changes, 1, null, null, null, false);                // number unique per tenant
        insertJob(owner, 7, "PENDING_APPROVAL", changes, 1, other, null, null, false);      // approver while waiting
        insertJob(owner, 8, "APPLIED", changes, 1, owner.userId(), null, null, false);      // own approval
        insertJob(owner, 9, "REJECTED", changes, 1, null, owner.userId(), null, false);     // own rejection
        insertJob(owner, 10, "REJECTED", changes, 1, null, null, null, false);              // rejected without a rejecter
        insertJob(owner, 11, "APPLIED", changes, 1, null, null, "why", false);              // reason only when rejected
        assertThat(longOf(owner, "select count(*) from bulk_update_job")).isEqualTo(2);

        // A decided job never changes and none is ever deleted.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update bulk_update_job set affected_count = 2"))).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("delete from bulk_update_job"))).isInstanceOf(DataAccessException.class);
        assertThat(longOf(owner, "select count(*) from bulk_update_job")).isEqualTo(2);
    }

    // ---------------------------------------------------------------- helpers

    /** Inserts a job row straight into the table; {@code ok} says whether the table should accept it. */
    private void insertJob(SignedUp who, long number, String status, String changes, int count, UUID approver,
            UUID rejecter, String reason, boolean ok) {
        Instant now = Instant.now();
        Runnable insert = () -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into bulk_update_job (id, tenant_id, job_number, entity, changes, affected_count, status,
                       approved_by, approved_at, rejected_by, rejected_at, reject_reason, applied_at, created_at,
                       created_by, updated_at)
                values (?, ?, ?, 'ITEM', cast(? as jsonb), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), number, changes, count, status,
                approver, approver == null ? null : Timestamp.from(now),
                rejecter, rejecter == null ? null : Timestamp.from(now), reason,
                "APPLIED".equals(status) ? Timestamp.from(now) : null, Timestamp.from(now), who.userId(),
                Timestamp.from(now)));
        if (ok) {
            insert.run();
        } else {
            assertThatThrownBy(insert::run).as("job %s %s", number, status).isInstanceOf(DataAccessException.class);
        }
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions send(SignedUp who, String url, Map<String, Object> body) throws Exception {
        return call(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)), who);
    }

    private ResultActions approve(String bearer, String id, long version) throws Exception {
        return mvc.perform(post(URL + "/" + id + "/approve").header("Authorization", bearer)
                .header("If-Match", "\"" + version + "\""));
    }

    private ResultActions reject(String bearer, String id, long version, String reason) throws Exception {
        MockHttpServletRequestBuilder req = post(URL + "/" + id + "/reject").header("Authorization", bearer)
                .header("If-Match", "\"" + version + "\"");
        if (reason != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("reason", reason)));
        }
        return mvc.perform(req);
    }

    /** A preview body: filter on a dosage form (active medicines by default) and the changes. */
    private static Map<String, Object> body(String dosageForm, Map<String, String> changes, Integer expected) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("entity", "ITEM");
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("dosageForm", dosageForm);
        m.put("filter", filter);
        m.put("changes", new LinkedHashMap<>(changes));
        if (expected != null) {
            m.put("expectedCount", expected);
        }
        return m;
    }

    private static Map<String, Object> create(String dosageForm, Map<String, String> changes, int expected) {
        return body(dosageForm, changes, expected);
    }

    private static Map<String, Object> filtered(Map<String, String> filter, String hsn) {
        Map<String, Object> m = body(null, Map.of("hsnCode", hsn), null);
        filterOf(m).putAll(filter);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> filterOf(Map<String, Object> body) {
        return (Map<String, Object>) body.get("filter");
    }

    private long longOf(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    /** One column of one medicine as text (null stays null). */
    private String row(SignedUp who, UUID id, String column) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select " + column + "::text from item where id = ?", String.class, id));
    }

    private String rowJob(SignedUp who, String id, String column) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select " + column + "::text from bulk_update_job where id = ?", String.class, UUID.fromString(id)));
    }

    private void setColumn(SignedUp who, UUID id, String column, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.update("update item set " + column + " = ? where id = ?", value, id));
    }

    private Map<String, Object> audit(SignedUp who, String entityType, UUID id) {
        return audit(who, entityType, id, null);
    }

    private Map<String, Object> audit(SignedUp who, String entityType, UUID id, String action) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForMap("""
                select action, summary, before::text as before, after::text as after from audit_log
                 where entity_type = ? and entity_id = ? and (?::text is null or action = ?) limit 1""",
                entityType, id.toString(), action, action));
    }

    private UUID category(SignedUp owner, UUID parent, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item_category (id, tenant_id, kind, parent_id, name, created_at, updated_at)
                values (?, ?, 'CATEGORY', ?, ?, now(), now())""", id, owner.tenantId(), parent, name));
        return id;
    }

    private UUID manufacturer(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, owner.tenantId(), name));
        return id;
    }

    /** {@code count} active tablets named "Item 00".., no HSN or brand: all match a Tablet filter. */
    private List<UUID> items(SignedUp owner, int count) {
        java.util.ArrayList<UUID> ids = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(item(owner, "Item %02d Tablet".formatted(i), "Tablet", null, null, true));
        }
        return ids;
    }

    private UUID item(SignedUp owner, String name, String dosageForm, String hsn, UUID manufacturerId, boolean active) {
        return item(owner, name, dosageForm, hsn, manufacturerId, active, null);
    }

    private UUID item(SignedUp owner, String name, String dosageForm, String hsn, UUID manufacturerId, boolean active,
            String schedule) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, manufacturer_id, dosage_form, hsn_code, is_active, schedule,
                                  created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, owner.tenantId(), name, manufacturerId, dosageForm, hsn, active, schedule, now, now));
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
