package com.setupsworks.marunthagam.modules.inventory;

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
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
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

/** MRP revision (INV-19): one batch or all, today or later, prices held to the MRP, old stock, history, refusals and tenants. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class MrpRevisionIntegrationTest {

    private static final String BASE = "/api/v1/stock/batches/";
    private static final String RECALLS = "/api/v1/stock/batches/recalls";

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

    private record World(UUID main, UUID twin, UUID other) {
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private World world(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID item = fx.item(who, "Amoxicillin 250", "AMX250");
        UUID main = fx.stocked(who, br.main(), item, "AM1", "10", "2");
        UUID twin = fx.stocked(who, br.second(), item, "AM1", "4", "2");
        UUID other = fx.stocked(who, br.main(), item, "AM2", "7", "2");
        return new World(main, twin, other);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static final String REVISIONS = "/api/v1/mrp-revisions";

    @Autowired
    com.setupsworks.marunthagam.modules.inventory.service.MrpRevisionService service;

    private UUID itemOf(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("select item_id from batch where id = ?", UUID.class, batch));
    }

    private static MockHttpServletRequestBuilder revise(UUID item, UUID batch, String mrp, String ptr, LocalDate from) {
        return post(REVISIONS).contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":\"%s\",\"batchId\":%s,\"mrp\":\"%s\",\"ptr\":%s,\"effectiveFrom\":\"%s\",\"reason\":\"Maker's price list 12\"}"
                .formatted(item, batch == null ? "null" : "\"" + batch + "\"", mrp, ptr == null ? "null" : "\"" + ptr + "\"", from));
    }

    private ResultActions expectCode(ResultActions r, int status, String code) throws Exception {
        return r.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void aLowerMrpReachesOldStockInEveryBranchAndKeepsTheHistory() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mrp-low", "items-terms");
        World w = world(owner);
        UUID item = itemOf(owner, w.main());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update batch set ptr = 16, pts = 15, selling_rate = 19 where id = ?", w.main()));

        // One batch (MRP 20): both branches change, the other batch does not. A rate above the new MRP must be given.
        expectCode(call(revise(item, w.main(), "15.50", null, today), owner), 400, "INVENTORY_MRP_PTR_NEEDED");
        call(revise(item, w.main(), "15.50", "12", today), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.lines[0].oldMrp").value("20.0000")).andExpect(jsonPath("$.lines[0].newMrp").value("15.5000"))
                .andExpect(jsonPath("$.lines[0].qtyOnHand").value("10.0000"));
        call(get(BASE + w.main()), owner).andExpect(jsonPath("$.mrp").value("15.5000")).andExpect(jsonPath("$.ptr").value("12.0000")).andExpect(jsonPath("$.qty").value("10.0000"));
        call(get(BASE + w.twin()), owner).andExpect(jsonPath("$.mrp").value("15.5000"));
        call(get(BASE + w.other()), owner).andExpect(jsonPath("$.mrp").value("20.0000"));
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject("select pts || '/' || selling_rate from batch where id = ?", String.class, w.main())))
                .isEqualTo("12.0000/15.5000");

        // Every batch of the medicine above 15: the two just changed, and the other one.
        call(revise(item, null, "15", "11", today), owner).andExpect(jsonPath("$.lines.length()").value(3)).andExpect(jsonPath("$.batchNo").doesNotExist());
        expectCode(call(revise(item, null, "15", "11", today), owner), 409, "INVENTORY_MRP_NOTHING_TO_CHANGE");
        call(get(REVISIONS + "?itemId=" + item), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.items[0].newMrp").value("15.0000"));
        // 3 batches came in at 20; then 2 + 3 changes.
        call(get(REVISIONS + "/price-history?itemId=" + item), owner).andExpect(jsonPath("$.items.length()").value(8))
                .andExpect(jsonPath("$.items[7].mrp").value("20.0000")).andExpect(jsonPath("$.items[7].oldMrp").doesNotExist());
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'BATCH' and entity_id = ?", Integer.class, w.main().toString())))
                .isEqualTo(2);
    }

    @Test
    void aLaterDateWaitsForTheJobAndCanBeCancelled() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mrp-later", "items-terms");
        World w = world(owner);
        UUID item = itemOf(owner, w.main());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String made = call(revise(item, null, "18", null, today.plusDays(3)), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.lines.length()").value(0)).andReturn().getResponse().getContentAsString();
        expectCode(call(revise(item, null, "17", null, today.plusDays(4)), owner), 409, "INVENTORY_MRP_ALREADY_SCHEDULED");
        assertThat(TenantContext.callAs(owner.tenantId(), null, service::applyDue)).isZero();
        call(get(BASE + w.main()), owner).andExpect(jsonPath("$.mrp").value("20.0000"));

        String id = com.jayway.jsonpath.JsonPath.read(made, "$.id");
        call(post(REVISIONS + "/" + id + "/cancel"), owner).andExpect(jsonPath("$.status").value("CANCELLED"));
        expectCode(call(post(REVISIONS + "/" + id + "/cancel"), owner), 409, "INVENTORY_MRP_NOT_SCHEDULED");

        call(revise(item, null, "17", null, today.plusDays(1)), owner).andExpect(status().isCreated());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update mrp_revision set effective_from = ? where status = 'SCHEDULED'", today));
        assertThat(TenantContext.callAs(owner.tenantId(), null, service::applyDue)).isEqualTo(1);
        assertThat(TenantContext.callAs(owner.tenantId(), null, service::applyDue)).isZero();
        call(get(BASE + w.main()), owner).andExpect(jsonPath("$.mrp").value("17.0000"));
    }

    @Test
    void refusalsPermissionsAndAnotherTenant() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mrp-no", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "mrp-no-b", "items-terms");
        World w = world(owner);
        UUID item = itemOf(owner, w.main());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        expectCode(call(revise(item, w.main(), "25", null, today), owner), 422, "INVENTORY_MRP_INCREASE_OFF");
        expectCode(call(revise(item, w.main(), "18", "19", today), owner), 400, "INVENTORY_MRP_RATE_ABOVE");
        expectCode(call(revise(item, w.main(), "18", null, today.minusDays(1)), owner), 400, "INVENTORY_MRP_DATE_INVALID");
        expectCode(call(revise(item, w.main(), "0.00", null, today), owner), 400, "COMMON_VALIDATION_FAILED");
        expectCode(call(revise(item, w.main(), "18.555", null, today), owner), 400, "COMMON_VALIDATION_FAILED");
        // The branch already holds this batch at 18 too.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at, updated_at)
                select gen_random_uuid(), tenant_id, branch_id, item_id, batch_no, expiry_date, 18, 'ACTIVE', now(), now() from batch where id = ?""", w.main()));
        expectCode(call(revise(item, w.main(), "18", null, today), owner), 409, "INVENTORY_MRP_BATCH_EXISTS");
        call(get(BASE + w.main()), owner).andExpect(jsonPath("$.mrp").value("20.0000"));

        String pharmacist = fx().staffBearer(owner, "PHARMACIST");
        mvc.perform(revise(item, w.main(), "17", null, today).header("Authorization", pharmacist)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/mrp-revisions?itemId=" + item).header("Authorization", pharmacist)).andExpect(status().isOk());
        call(revise(item, w.main(), "17", null, today), other).andExpect(status().isNotFound());
        call(get(REVISIONS + "?itemId=" + item), other).andExpect(status().isNotFound());
        call(get(REVISIONS + "/price-history?itemId=" + item), other).andExpect(status().isNotFound());
        String id = com.jayway.jsonpath.JsonPath.read(call(revise(item, w.main(), "17", null, today.plusDays(2)), owner).andReturn().getResponse().getContentAsString(), "$.id");
        call(post(REVISIONS + "/" + id + "/cancel"), other).andExpect(status().isNotFound());

        // With the setting on, one named batch may go up.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'stock.mrp_increase_allowed', 'true', now())", owner.tenantId()));
        call(revise(item, w.other(), "25", null, today), owner).andExpect(status().isCreated());
        call(get(BASE + w.other()), owner).andExpect(jsonPath("$.mrp").value("25.0000"));
    }
}
