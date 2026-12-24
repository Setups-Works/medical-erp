package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
 * Giving a batch a batch category and the stock-by-category report (IJX-03) on PostgreSQL 17: set, change and remove a
 * category with If-Match, only the chosen batch row changes, an inactive or unknown category is refused, choosing the
 * same one writes nothing, audit, permissions, the report's totals and branch filter, the database's tenant guard and
 * another tenant. Synthetic stock only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BatchCategoryAssignIntegrationTest {

    private static final String BATCHES = "/api/v1/stock/batches/";
    private static final String REPORT = "/api/v1/stock/by-category";
    private static final String CATEGORIES = "/api/v1/batch-categories";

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

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID category(SignedUp who, String code, String name) throws Exception {
        String body = call(post(CATEGORIES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"name\":\"%s\"}".formatted(code, name)), who).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private static MockHttpServletRequestBuilder assign(UUID batch, UUID category, int version) {
        return put(BATCHES + batch + "/category").contentType(MediaType.APPLICATION_JSON)
                .header("If-Match", "\"" + version + "\"")
                .content(category == null ? "{\"categoryId\":null}" : "{\"categoryId\":\"%s\"}".formatted(category));
    }

    @Test
    void setChangeAndRemoveACategoryAndAuditIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bc-set", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Insulin 100", "INS100");
        UUID main = fx.stocked(owner, br.main(), item, "IN1", "10", "2");
        UUID twin = fx.stocked(owner, br.second(), item, "IN1", "4", "2");
        UUID cold = category(owner, "COLD", "Cold chain");
        UUID high = category(owner, "HIGH", "High value");

        call(get(BATCHES + main), owner).andExpect(jsonPath("$.categoryId").doesNotExist());
        call(assign(main, cold, 0), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.categoryId").value(cold.toString()))
                .andExpect(jsonPath("$.categoryCode").value("COLD"))
                .andExpect(jsonPath("$.categoryName").value("Cold chain"));
        // only that row changed
        call(get(BATCHES + twin), owner).andExpect(jsonPath("$.categoryId").doesNotExist());

        // stale version, same category again (nothing written), a different one, then none
        call(assign(main, high, 0), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(assign(main, cold, 1), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        call(assign(main, high, 1), owner).andExpect(jsonPath("$.categoryCode").value("HIGH"));
        call(assign(main, null, 2), owner).andExpect(status().isOk()).andExpect(jsonPath("$.categoryId").doesNotExist());
        call(put(BATCHES + main + "/category").contentType(MediaType.APPLICATION_JSON).content("{}"), owner)
                .andExpect(status().is(428));

        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'BATCH' and entity_id = ?", Integer.class, main.toString()));
        assertThat(audited).isEqualTo(3);
        // no stock moved
        call(get(BATCHES + main), owner).andExpect(jsonPath("$.qty").value("10.0000"));
    }

    @Test
    void anInactiveOrUnknownCategoryIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bc-bad", "items-terms");
        LedgerFixture fx = fx();
        UUID item = fx.item(owner, "Insulin 100", "INS100");
        UUID batch = fx.stocked(owner, fx.branches(owner).main(), item, "IN1", "10", "2");
        UUID old = category(owner, "OLD", "Old group");
        call(assign(batch, old, 0), owner).andExpect(status().isOk());
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update batch_category set is_active = false where id = ?", old));
        UUID fresh = category(owner, "NEW", "New group");
        call(assign(batch, UUID.randomUUID(), 1), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));
        call(assign(UUID.randomUUID(), fresh, 0), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        // the batch keeps an inactive category it already has (choosing it again is a no-op); a new link to it is refused
        call(assign(batch, old, 1), owner).andExpect(status().isOk());
        call(assign(batch, null, 1), owner).andExpect(status().isOk());
        call(assign(batch, old, 2), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_INACTIVE"));
    }

    @Test
    void reportGroupsStockByCategoryWithANoCategoryRow() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bc-report", "items-terms");
        LedgerFixture fx = fx();
        LedgerFixture.Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Insulin 100", "INS100");
        UUID a = fx.stocked(owner, br.main(), item, "IN1", "10", "2");
        UUID b = fx.stocked(owner, br.second(), item, "IN2", "5", "3");
        UUID c = fx.stocked(owner, br.main(), item, "IN3", "7", "1");
        UUID cold = category(owner, "COLD", "Cold chain");
        category(owner, "HIGH", "High value");
        call(assign(a, cold, 0), owner).andExpect(status().isOk());
        call(assign(b, cold, 0), owner).andExpect(status().isOk());

        call(get(REPORT), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].code").value("COLD"))
                .andExpect(jsonPath("$.items[0].batchCount").value(2))
                .andExpect(jsonPath("$.items[0].qty").value("15.0000"))
                .andExpect(jsonPath("$.items[0].value").value("35.0000"))
                .andExpect(jsonPath("$.items[1].code").value("HIGH"))
                .andExpect(jsonPath("$.items[1].batchCount").value(0))
                .andExpect(jsonPath("$.items[1].value").value("0.0000"))
                .andExpect(jsonPath("$.items[2].categoryId").doesNotExist())
                .andExpect(jsonPath("$.items[2].qty").value("7.0000"))
                .andExpect(jsonPath("$.totalQty").value("22.0000"))
                .andExpect(jsonPath("$.totalValue").value("42.0000"))
                .andExpect(jsonPath("$.totalBatches").value(3));
        call(get(REPORT + "?branchId=" + br.second()), owner).andExpect(jsonPath("$.items[0].batchCount").value(1))
                .andExpect(jsonPath("$.items[0].qty").value("5.0000"))
                .andExpect(jsonPath("$.items[2].batchCount").value(0));
        call(get(REPORT + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        assertThat(c).isNotNull();
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bc-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bc-b", "items-terms");
        LedgerFixture fx = fx();
        UUID item = fx.item(a, "Insulin 100", "INS100");
        UUID batch = fx.stocked(a, fx.branches(a).main(), item, "IN1", "10", "2");
        UUID cold = category(a, "COLD", "Cold chain");
        UUID theirs = category(b, "COLD", "Cold chain");

        mvc.perform(get(REPORT)).andExpect(status().isUnauthorized());
        mvc.perform(assign(batch, cold, 0)).andExpect(status().isUnauthorized());
        // a pharmacist can read the report but not change a category; a cashier can do neither
        String pharmacist = fx.staffBearer(a, "PHARMACIST");
        mvc.perform(get(REPORT).header("Authorization", pharmacist)).andExpect(status().isOk());
        mvc.perform(assign(batch, cold, 0).header("Authorization", pharmacist)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(REPORT).header("Authorization", fx.staffBearer(a, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        mvc.perform(assign(batch, cold, 0).header("Authorization", fx.staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isOk());

        // another business sees none of it and cannot use ours
        call(get(REPORT), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalBatches").value(0));
        call(assign(batch, theirs, 0), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_NOT_FOUND"));
        call(assign(batch, theirs, 1), a).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));
        // the database refuses a link to another business's category even with plain SQL
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update batch set batch_category_id = ? where id = ?", theirs, batch)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
