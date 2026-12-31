package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;
import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Discontinued items (/masters/items/discontinued, CAT-28) on PostgreSQL 17: flag, change and resume under If-Match,
 * the date / reason / replacement rules, the page list, the marker on the Medicine list and details, the audit
 * entries, permissions, cross-tenant isolation, the database constraints and the facade seam. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemDiscontinuationIntegrationTest {

    private static final String URL = "/api/v1/items/";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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

    @Autowired
    CatalogFacade catalog;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void flagChangeAndResumeWithAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discsave", "items-terms");
        UUID id = item(owner, "OLD1", "Oldcip 500 Tablet", true);
        UUID better = item(owner, "NEW1", "Newcip 500 Tablet", true);
        UUID best = item(owner, "NEW2", "Bestcip 500 Tablet", true);

        // Flag it: date, reason and a replacement. The medicine stays active and visible.
        flag(owner, id, 0, TODAY.minusDays(5), "  Maker stopped making it  ", better).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.discontinuedAt").value(TODAY.minusDays(5).toString()))
                .andExpect(jsonPath("$.discontinuedReason").value("Maker stopped making it"))
                .andExpect(jsonPath("$.replacement.id").value(better.toString()))
                .andExpect(jsonPath("$.replacement.name").value("Newcip 500 Tablet"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(1));
        call(get(URL + id), owner).andExpect(jsonPath("$.discontinuedReason").value("Maker stopped making it"))
                .andExpect(jsonPath("$.replacement.name").value("Newcip 500 Tablet"));
        assertThat(count(owner, "select count(*) from item where is_active and discontinued_at is not null")).isEqualTo(1);

        Map<String, Object> created = audit(owner, id, 0);
        assertThat(created.get("action")).isEqualTo("UPDATE");
        assertThat(created.get("summary")).isEqualTo("Marked Oldcip 500 Tablet discontinued");
        assertThat((String) created.get("after")).contains("Maker stopped making it", "Newcip 500 Tablet",
                TODAY.minusDays(5).toString());

        // The same values again: no new version, no audit entry.
        flag(owner, id, 1, TODAY.minusDays(5), "Maker stopped making it", better).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and entity_id = '" + id + "'"))
                .isEqualTo(1);

        // Change the reason and the replacement; the audit entry keeps only what changed.
        flag(owner, id, 1, TODAY.minusDays(5), "Withdrawn by the maker", best).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.replacement.name").value("Bestcip 500 Tablet"));
        Map<String, Object> changed = audit(owner, id, 0);
        assertThat(changed.get("summary")).isEqualTo("Changed the discontinuation of Oldcip 500 Tablet");
        assertThat((String) changed.get("before")).contains("Maker stopped making it", "Newcip 500 Tablet")
                .doesNotContain("discontinuedAt");
        assertThat((String) changed.get("after")).contains("Withdrawn by the maker", "Bestcip 500 Tablet");

        // Replacement is optional: dropping it clears it.
        flag(owner, id, 2, TODAY, "Withdrawn by the maker", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.replacement").doesNotExist())
                .andExpect(jsonPath("$.discontinuedAt").value(TODAY.toString()));

        // Resume: back in use, all three cleared, audited.
        call(post(URL + id + "/resume").header("If-Match", "\"3\""), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"4\""))
                .andExpect(jsonPath("$.discontinuedAt").doesNotExist())
                .andExpect(jsonPath("$.discontinuedReason").doesNotExist())
                .andExpect(jsonPath("$.replacement").doesNotExist())
                .andExpect(jsonPath("$.active").value(true));
        Map<String, Object> resumed = audit(owner, id, 0);
        assertThat(resumed.get("summary")).isEqualTo("Put Oldcip 500 Tablet back in use");
        assertThat((String) resumed.get("before")).contains("Withdrawn by the maker");
        // Resuming a medicine already in use writes nothing.
        call(post(URL + id + "/resume").header("If-Match", "\"4\""), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"4\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and entity_id = '" + id + "'"))
                .isEqualTo(4);
        assertThat(count(owner, "select count(*) from item where discontinued_at is not null")).isZero();
    }

    @Test
    void refusesBadDatesReasonsAndStaleWrites() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discrules", "items-terms");
        UUID id = item(owner, "R1", "Rule Tablet", true);

        // Date: required, not in the future (today is fine).
        flag(owner, id, 0, TODAY.plusDays(1), "Maker stopped", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_DISCONTINUE_DATE_FUTURE"));
        Map<String, Object> noDate = new LinkedHashMap<>();
        noDate.put("reason", "Maker stopped");
        send(owner, id, "0", noDate).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("discontinuedAt"))
                .andExpect(jsonPath("$.errors[0].message").value("Choose the date it was discontinued."));
        Map<String, Object> badDate = body(TODAY, "Maker stopped", null);
        badDate.put("discontinuedAt", "03/12/2026");
        send(owner, id, "0", badDate).andExpect(status().isBadRequest());

        // Reason: 3 to 200 characters once trimmed.
        for (String bad : new String[] { "ab", "  ab  ", "   ", "x".repeat(201) }) {
            flag(owner, id, 0, TODAY, bad, null).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("reason"))
                    .andExpect(jsonPath("$.errors[0].message").value("Give a reason of 3 to 200 characters."));
        }
        Map<String, Object> noReason = new LinkedHashMap<>();
        noReason.put("discontinuedAt", TODAY.toString());
        send(owner, id, "0", noReason).andExpect(status().isBadRequest());
        flag(owner, id, 0, TODAY, "abc", null).andExpect(status().isOk());
        flag(owner, id, 1, TODAY, "x".repeat(200), null).andExpect(status().isOk());

        // If-Match is required (428), unreadable (400) and must be current (409).
        send(owner, id, null, body(TODAY, "Maker stopped", null)).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        send(owner, id, "abc", body(TODAY, "Maker stopped", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_IF_MATCH_INVALID"));
        flag(owner, id, 0, TODAY, "Maker stopped", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(URL + id + "/resume"), owner).andExpect(status().isPreconditionRequired());
        call(post(URL + id + "/resume").header("If-Match", "\"0\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        call(put(URL + Uuids.v7() + "/discontinuation").header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body(TODAY, "Maker stopped", null))),
                owner).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        call(post(URL + Uuids.v7() + "/resume").header("If-Match", "\"0\""), owner).andExpect(status().isNotFound());
        // Refused calls changed nothing: still version 2 from the two accepted saves.
        call(get(URL + id), owner).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void replacementRulesAndInactiveMedicines() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discrepl", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "discrepl2", "items-terms");
        UUID id = item(owner, "A1", "Alpha Tablet", true);
        UUID inactive = item(owner, "A2", "Dormant Tablet", false);
        UUID flagged = item(owner, "A3", "Flagged Tablet", true);
        UUID foreign = item(other, "B1", "Foreign Tablet", true);
        flag(owner, flagged, 0, TODAY, "Maker stopped", null).andExpect(status().isOk());

        String invalid = "CATALOG_ITEM_REPLACEMENT_INVALID";
        flag(owner, id, 0, TODAY, "Maker stopped", id).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(invalid))
                .andExpect(jsonPath("$.detail").value("A medicine can't replace itself."));
        flag(owner, id, 0, TODAY, "Maker stopped", inactive).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(invalid))
                .andExpect(jsonPath("$.detail").value("The replacement must be an active medicine."));
        flag(owner, id, 0, TODAY, "Maker stopped", flagged).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(invalid))
                .andExpect(jsonPath("$.detail").value("The replacement is itself discontinued. Choose another one."));
        // Another tenant's medicine and an unknown id look the same: 422 with no hint that it exists elsewhere.
        flag(owner, id, 0, TODAY, "Maker stopped", foreign).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(invalid))
                .andExpect(jsonPath("$.detail").value("Choose a replacement from your medicines."));
        flag(owner, id, 0, TODAY, "Maker stopped", Uuids.v7()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(invalid));

        // An inactive medicine can't be flagged.
        flag(owner, inactive, 0, TODAY, "Maker stopped", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_DISCONTINUE_INACTIVE"));

        // Nothing was written by the refused calls.
        call(get(URL + id), owner).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.discontinuedAt").doesNotExist());
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and entity_id = '" + id + "'"))
                .isZero();
    }

    @Test
    void pageListFiltersSortsAndPages() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "disclist", "items-terms");
        UUID maker = manufacturer(owner, "Alpha Remedies Ltd");
        UUID old = item(owner, "L1", "Zeta Tablet", true);
        UUID recentB = item(owner, "L2", "Beta Tablet", true);
        UUID recentA = item(owner, "L3", "Acid Syrup", true);
        UUID inUse = item(owner, "L4", "Plain Tablet", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set manufacturer_id = ? where id = ?", maker, old));
        flag(owner, old, 0, TODAY.minusDays(30), "Maker stopped", recentB).andExpect(status().isOk());
        flag(owner, recentB, 0, TODAY.minusDays(1), "Poor demand", null).andExpect(status().isOk());
        flag(owner, recentA, 0, TODAY.minusDays(1), "Poor demand", null).andExpect(status().isOk());

        // Newest date first, then by name; medicines in use are not listed.
        call(get(URL + "discontinued"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Acid Syrup"))
                .andExpect(jsonPath("$.items[1].name").value("Beta Tablet"))
                .andExpect(jsonPath("$.items[2].name").value("Zeta Tablet"))
                .andExpect(jsonPath("$.items[2].code").value("L1"))
                .andExpect(jsonPath("$.items[2].manufacturerName").value("Alpha Remedies Ltd"))
                .andExpect(jsonPath("$.items[2].discontinuedAt").value(TODAY.minusDays(30).toString()))
                .andExpect(jsonPath("$.items[2].reason").value("Maker stopped"))
                .andExpect(jsonPath("$.items[2].replacement.id").value(recentB.toString()))
                .andExpect(jsonPath("$.items[2].replacement.name").value("Beta Tablet"))
                .andExpect(jsonPath("$.items[2].version").value(1))
                .andExpect(jsonPath("$.items[0].replacement").doesNotExist());

        // Search 2+ letters; one letter is refused like the Medicine list.
        call(get(URL + "discontinued").param("q", "zeta"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(old.toString()));
        call(get(URL + "discontinued").param("q", "plain"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "discontinued").param("q", "z"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));

        // Paging.
        call(get(URL + "discontinued").param("size", "2").param("page", "1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Zeta Tablet"));
        call(get(URL + "discontinued").param("page", "5"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(URL + "discontinued").param("size", "0"), owner).andExpect(status().isBadRequest());

        // The marker on the Medicine list (the medicine stays listed) and on details.
        call(get("/api/v1/items").param("q", "zeta"), owner).andExpect(jsonPath("$.items[0].discontinued").value(true))
                .andExpect(jsonPath("$.items[0].active").value(true));
        call(get("/api/v1/items").param("q", "plain"), owner).andExpect(jsonPath("$.items[0].discontinued").value(false));
        call(get(URL + inUse), owner).andExpect(jsonPath("$.discontinuedAt").doesNotExist());
    }

    @Test
    void permissionsAndAnotherTenantsMedicines() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "discpermsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "discpermsb", "items-terms");
        UUID id = item(a, "PA", "Tenant A Tablet", true);
        UUID flaggedA = item(a, "PB", "Tenant A Flagged", true);
        flag(a, flaggedA, 0, TODAY, "Maker stopped", null).andExpect(status().isOk());
        UUID idB = item(b, "QB", "Tenant B Tablet", true);

        // Another tenant can neither flag, resume nor list tenant A's medicines (404, as if they didn't exist).
        flag(b, id, 0, TODAY, "Taking over", null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        call(post(URL + flaggedA + "/resume").header("If-Match", "\"1\""), b).andExpect(status().isNotFound());
        call(get(URL + "discontinued"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        // ...nor use them as a replacement.
        flag(b, idB, 0, TODAY, "Maker stopped", id).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_REPLACEMENT_INVALID"));
        call(get(URL + flaggedA), a).andExpect(jsonPath("$.discontinuedReason").value("Maker stopped"))
                .andExpect(jsonPath("$.version").value(1));
        call(get(URL + "discontinued"), a).andExpect(jsonPath("$.totalItems").value(1));

        // Owner, inventory manager and pharmacist may flag and resume.
        for (String role : new String[] { "INVENTORY_MANAGER", "PHARMACIST" }) {
            String who = staffBearer(a, role);
            long version = version(a, id);
            mvc.perform(put(URL + id + "/discontinuation").header("Authorization", who).header("If-Match", "\"" + version + "\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body(TODAY, "Stopped by " + role, null))))
                    .andExpect(status().isOk());
            mvc.perform(post(URL + id + "/resume").header("Authorization", who).header("If-Match", "\"" + (version + 1) + "\""))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.discontinuedAt").doesNotExist());
        }

        // Branch manager, billing operator and accountant may not write; the first two may read the list.
        for (String role : new String[] { "BRANCH_MANAGER", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String who = staffBearer(a, role);
            mvc.perform(put(URL + id + "/discontinuation").header("Authorization", who).header("If-Match", "\"" + version(a, id) + "\"")
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body(TODAY, "Not allowed", null))))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(post(URL + flaggedA + "/resume").header("Authorization", who).header("If-Match", "\"1\""))
                    .andExpect(status().isForbidden());
            if (!role.equals("ACCOUNTANT")) {
                mvc.perform(get(URL + "discontinued").header("Authorization", who)).andExpect(status().isOk());
            }
        }
        call(get(URL + flaggedA), a).andExpect(jsonPath("$.discontinuedReason").value("Maker stopped"));

        // Not signed in.
        mvc.perform(get(URL + "discontinued")).andExpect(status().isUnauthorized());
        mvc.perform(put(URL + id + "/discontinuation").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body(TODAY, "Maker stopped", null)))).andExpect(status().isUnauthorized());
        mvc.perform(post(URL + id + "/resume").header("If-Match", "\"0\"")).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseConstraintsHoldTheShape() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discdb", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "discdb2", "items-terms");
        UUID id = item(owner, "D1", "Database Tablet", true);
        UUID second = item(owner, "D2", "Second Tablet", true);
        UUID foreign = item(other, "E1", "Foreign Tablet", true);

        sqlRefused(owner, "update item set discontinued_reason = 'Maker stopped' where id = ?", id); // reason without date
        sqlRefused(owner, "update item set discontinued_at = current_date where id = ?", id); // date without reason
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = 'ab' where id = ?", id);
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = repeat('x', 201) where id = ?", id);
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = '   ab   ' where id = ?", id);
        sqlRefused(owner, "update item set replacement_item_id = '" + second + "' where id = ?", id); // replacement without flag
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = 'Maker stopped', "
                + "replacement_item_id = id where id = ?", id); // itself
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = 'Maker stopped', "
                + "replacement_item_id = '" + foreign + "' where id = ?", id); // another tenant's medicine
        sqlRefused(owner, "update item set discontinued_at = current_date, discontinued_reason = 'Maker stopped', "
                + "replacement_item_id = '" + Uuids.v7() + "' where id = ?", id); // unknown
        assertThat(count(owner, "select count(*) from item where discontinued_at is not null")).isZero();

        // A well-formed flag is accepted.
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update item set discontinued_at = current_date, discontinued_reason = 'Maker stopped', "
                        + "replacement_item_id = ? where id = ?", second, id))).isEqualTo(1);
    }

    @Test
    void facadeSaysWhetherAMedicineIsDiscontinuedForTheCallersTenantOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "discfacadea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "discfacadeb", "items-terms");
        UUID inUse = item(a, "FA", "In Use Tablet", true);
        UUID gone = item(a, "FB", "Gone Tablet", true);
        flag(a, gone, 0, TODAY, "Maker stopped", null).andExpect(status().isOk());

        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> catalog.isDiscontinued(gone))).isTrue();
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> catalog.isDiscontinued(inUse))).isFalse();
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> catalog.isDiscontinued(Uuids.v7()))).isFalse();
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> catalog.isDiscontinued(gone))).isFalse();
        call(post(URL + gone + "/resume").header("If-Match", "\"1\""), a).andExpect(status().isOk());
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> catalog.isDiscontinued(gone))).isFalse();
    }

    // ---------------------------------------------------------------- helpers

    private void sqlRefused(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions flag(SignedUp who, UUID id, long version, LocalDate date, String reason, UUID replacement)
            throws Exception {
        return send(who, id, "\"" + version + "\"", body(date, reason, replacement));
    }

    private ResultActions send(SignedUp who, UUID id, String ifMatch, Map<String, Object> body) throws Exception {
        MockHttpServletRequestBuilder req = put(URL + id + "/discontinuation").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body));
        if (ifMatch != null) {
            req = req.header("If-Match", ifMatch);
        }
        return call(req, who);
    }

    private static Map<String, Object> body(LocalDate date, String reason, UUID replacement) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("discontinuedAt", date.toString());
        m.put("reason", reason);
        if (replacement != null) {
            m.put("replacementItemId", replacement.toString());
        }
        return m;
    }

    /** The n-th newest audit entry of the medicine (0 = latest). */
    private Map<String, Object> audit(SignedUp who, UUID id, int skip) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForMap("""
                select action, summary, before::text as before, after::text as after from audit_log
                 where entity_type = 'ITEM' and entity_id = ? order by at desc, id desc offset ? limit 1""",
                id.toString(), skip));
    }

    private long version(SignedUp who, UUID id) {
        Long v = TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select version from item where id = ?", Long.class, id));
        return v == null ? 0 : v;
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private UUID manufacturer(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, owner.tenantId(), name));
        return id;
    }

    private UUID item(SignedUp owner, String code, String name, boolean active) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, dosage_form, pack_type, pack_quantity, pack_label,
                                  is_active, created_at, updated_at)
                values (?, ?, ?, ?, 'Tablet', 'Strip', 15.000, 'strip of 15 tablets', ?, ?, ?)""",
                id, owner.tenantId(), code, name, active, now, now));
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
