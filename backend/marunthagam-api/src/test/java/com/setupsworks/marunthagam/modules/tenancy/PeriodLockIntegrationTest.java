package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Period lock (PLT-23): locking and unlocking with reasons, overlap and range rules, and that nothing is posted, back-dated or reversed into a locked range. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class PeriodLockIntegrationTest {

    private static final String BASE = "/api/v1/period-locks";
    private static final String BOOKS = "/api/v1/accounting/cash-entries";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void aLockedRangeRefusesPostingBackDatingAndReversalAndAnUnlockNeedsAReason() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "plock", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "plockb", "items-terms");
        UUID company = company(a);
        UUID otherCompany = company(b);
        LocalDate today = LocalDate.now(IST);
        String from = today.minusDays(20).toString();
        String to = today.minusDays(10).toString();
        String list = call(get(BOOKS + "?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String account = JsonPath.read(list, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();

        // An entry dated inside the range is posted while the books are open, and one today.
        UUID early = UUID.randomUUID();
        entry(a, early, today.minusDays(15).toString(), account, cash).andExpect(status().isOk());
        UUID recent = UUID.randomUUID();
        entry(a, recent, today.toString(), account, cash).andExpect(status().isOk());

        // Validation.
        lock(a, company, today.plusDays(1).toString(), today.plusDays(2).toString(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_FUTURE"));
        lock(a, company, to, from, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_RANGE_INVALID"));
        lock(a, company, today.minusDays(800).toString(), today.toString(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_TOO_LONG"));
        lock(a, UUID.randomUUID(), from, to, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_COMPANY_INVALID"));
        lock(a, otherCompany, from, to, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_COMPANY_INVALID"));

        // Lock the range: it lists with its company; an overlap is refused.
        String made = lock(a, company, from, to, "Month end").andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.status").value("LOCKED")).andExpect(jsonPath("$.note").value("Month end")).andReturn()
                .getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        lock(a, company, today.minusDays(12).toString(), today.minusDays(5).toString(), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_OVERLAP"));
        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.companies.length()").value(1)).andExpect(jsonPath("$.items[0].companyName").value("Test Medicals")).andExpect(jsonPath("$.maxDays").value(366));
        call(get(BASE + "?status=NOPE"), a).andExpect(status().isBadRequest());

        // Nothing can be posted or back-dated into it; today is open; a reversal of an entry dated inside it is refused; one dated outside it works.
        entry(a, UUID.randomUUID(), today.minusDays(12).toString(), account, cash).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PERIOD_LOCKED"));
        entry(a, UUID.randomUUID(), today.minusDays(5).toString(), account, cash).andExpect(status().isOk());
        call(post(BOOKS + "/" + early + "/reverse?type=EXPENSE"), a).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PERIOD_LOCKED"));
        call(post(BOOKS + "/" + recent + "/reverse?type=EXPENSE"), a).andExpect(status().isOk());
        // Another business is not affected by this lock.
        String list2 = call(get(BOOKS + "?type=EXPENSE"), b).andReturn().getResponse().getContentAsString();
        entry(b, UUID.randomUUID(), today.minusDays(12).toString(), JsonPath.read(list2, "$.accounts[0].id"), JsonPath.<List<String>>read(list2, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst()).andExpect(status().isOk());

        // Unlock: another business can't, a reason is needed, the version is checked; then the same entry posts and the row stays as history.
        unlock(b, id, 0, "{\"reason\":\"Mistaken lock\"}").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_NOT_FOUND"));
        mvc.perform(post(BASE + "/" + id + "/unlock").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Late bill\"}")).andExpect(status().isPreconditionRequired());
        unlock(a, id, 9, "{\"reason\":\"Late bill\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        unlock(a, id, 0, "{\"reason\":\"ab\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_REASON_INVALID"));
        unlock(a, id, 0, "{\"reason\":\"A late supplier bill must be booked\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UNLOCKED")).andExpect(jsonPath("$.unlockReason").value("A late supplier bill must be booked"));
        unlock(a, id, 1, "{\"reason\":\"again please\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PERIOD_LOCK_NOT_LOCKED"));
        entry(a, UUID.randomUUID(), today.minusDays(12).toString(), account, cash).andExpect(status().isOk());
        call(post(BOOKS + "/" + early + "/reverse?type=EXPENSE"), a).andExpect(status().isOk());
        call(get(BASE + "?status=UNLOCKED"), a).andExpect(jsonPath("$.items.length()").value(1));
        call(get(BASE + "?status=LOCKED"), a).andExpect(jsonPath("$.items.length()").value(0));
        // The range can be locked again after the unlock.
        lock(a, company, from, to, null).andExpect(status().isCreated());
        call(get(BASE), b).andExpect(jsonPath("$.items.length()").value(0));

        // An accountant may lock but not unlock.
        String accountant = staff(a, "ACCOUNTANT");
        String second = JsonPath.read(mvc.perform(post(BASE).header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\"%s\",\"fromDate\":\"%s\",\"toDate\":\"%s\"}".formatted(company, today.minusDays(40), today.minusDays(30)))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post(BASE + "/" + second + "/unlock").header("Authorization", accountant).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"I want it\"}")).andExpect(status().isForbidden());
    }

    private ResultActions entry(SignedUp who, UUID id, String date, String account, String money) throws Exception {
        return mvc.perform(post(BOOKS).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"EXPENSE\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"100.00\",\"narration\":\"Test\"}".formatted(id, date, account, money)));
    }

    private ResultActions lock(SignedUp who, UUID company, String from, String to, String note) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\"%s\",\"fromDate\":\"%s\",\"toDate\":\"%s\"%s}".formatted(company, from, to, note == null ? "" : ",\"note\":\"" + note + "\"")));
    }

    private ResultActions unlock(SignedUp who, String id, long version, String json) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/unlock").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private UUID company(SignedUp who) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                id, who.tenantId()));
        return id;
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
