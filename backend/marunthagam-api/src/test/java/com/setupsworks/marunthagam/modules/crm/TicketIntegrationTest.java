package com.setupsworks.marunthagam.modules.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** CRM-07: tickets get numbers and a deadline from their priority, keep their history, need a resolution to close, and belong to one business. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false"
})
@AutoConfigureMockMvc
class TicketIntegrationTest {

    private static final String URL = "/api/v1/crm/tickets";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwords;
    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwords.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private static String open(UUID id, String contact, String subject, String category, String priority) {
        return "{\"id\":\"%s\",\"contact\":\"%s\",\"subject\":\"%s\",\"description\":\"Strips arrived damaged\",\"category\":\"%s\",\"priority\":\"%s\"}".formatted(id, contact, subject, category, priority);
    }

    private static String change(String status, String priority, String assignee, String resolution) {
        return "{\"subject\":\"Damaged strips\",\"description\":\"Strips arrived damaged\",\"category\":\"ORDER\",\"priority\":\"%s\",\"status\":\"%s\",\"assigneeId\":%s,\"resolution\":%s}"
                .formatted(priority, status, assignee == null ? "null" : "\"" + assignee + "\"", resolution == null ? "null" : "\"" + resolution + "\"");
    }

    @Test
    void aTicketRunsFromOpenToClosedWithItsHistory() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "tic-a", "crm-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "tic-b", "crm-terms");
        String b = owner.bearer();
        mvc.perform(get(URL + "/options").header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.categories.length()").value(5)).andExpect(jsonPath("$.priorities.length()").value(4))
                .andExpect(jsonPath("$.assignees.length()").value(1));

        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "Ravi", " ", "ORDER", "NORMAL"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("subject"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "", "S", "ORDER", "NORMAL"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("contact"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "Ravi", "S", "NOPE", "NORMAL"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("category"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "Ravi", "S", "ORDER", "NOPE"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("priority"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "Ravi", "S", "ORDER", "NORMAL").replace("}", ",\"billNo\":\"NOPE\"}"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("billNo"));

        UUID id = Uuids.v7();
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(id, "Ravi", "Damaged strips", "ORDER", "NORMAL"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket.number").value(1)).andExpect(jsonPath("$.ticket.status").value("OPEN")).andExpect(jsonPath("$.ticket.overdue").value(false));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(id, "Ravi", "Damaged strips", "ORDER", "NORMAL"))).andExpect(status().isCreated()).andExpect(jsonPath("$.ticket.number").value(1));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "Meena", "Wrong total", "BILLING", "URGENT"))).andExpect(jsonPath("$.ticket.number").value(2));
        // Most urgent deadline first; search by number or name.
        mvc.perform(get(URL).header("Authorization", b)).andExpect(jsonPath("$.open").value(2)).andExpect(jsonPath("$.items[0].number").value(2));
        mvc.perform(get(URL).param("q", "#1").header("Authorization", b)).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].contact").value("Ravi"));
        mvc.perform(get(URL + "?priority=URGENT").header("Authorization", b)).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get(URL + "?status=BOGUS").header("Authorization", b)).andExpect(status().isBadRequest());
        // A passed deadline shows as overdue.
        TenantContext.runAsSystem(() -> jdbc.update("update crm_ticket set due_at = now() - interval '1 hour' where id = ?", id));
        mvc.perform(get(URL).header("Authorization", b)).andExpect(jsonPath("$.overdue").value(1));

        String me = owner.userId().toString();
        String url = URL + "/" + id;
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change("CLOSED", "NORMAL", null, "Done"))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CRM_TICKET_NOT_RESOLVED"));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change("RESOLVED", "NORMAL", null, null))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("resolution"));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change("IN_PROGRESS", "HIGH", UUID.randomUUID().toString(), null))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("assigneeId"));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change("IN_PROGRESS", "HIGH", me, null))).andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS")).andExpect(jsonPath("$.ticket.assigneeName").isNotEmpty()).andExpect(jsonPath("$.notes[0].kind").value("CHANGE")).andExpect(jsonPath("$.ticket.version").value(1));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change("WAITING", "HIGH", me, null))).andExpect(status().isConflict());
        UUID note = Uuids.v7();
        String noteBody = "{\"id\":\"%s\",\"body\":\"Called the courier\"}".formatted(note);
        mvc.perform(post(url + "/notes").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(noteBody)).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(2));
        mvc.perform(post(url + "/notes").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(noteBody)).andExpect(jsonPath("$.notes.length()").value(2));
        mvc.perform(post(url + "/notes").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"body\":\" \"}".formatted(Uuids.v7()))).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content(change("RESOLVED", "HIGH", me, "Replaced the strips"))).andExpect(status().isOk()).andExpect(jsonPath("$.ticket.overdue").value(false));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"2\"").contentType(MediaType.APPLICATION_JSON).content(change("CLOSED", "HIGH", me, "Replaced the strips"))).andExpect(status().isOk()).andExpect(jsonPath("$.ticket.status").value("CLOSED"));
        mvc.perform(get(URL + "?status=ACTIVE").header("Authorization", b)).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(put(url).header("Authorization", b).header("If-Match", "\"3\"").contentType(MediaType.APPLICATION_JSON).content(change("OPEN", "HIGH", me, null))).andExpect(status().isOk()).andExpect(jsonPath("$.ticket.resolution").doesNotExist());

        // Another business sees nothing.
        mvc.perform(get(URL).header("Authorization", other.bearer())).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.open").value(0));
        mvc.perform(get(url).header("Authorization", other.bearer())).andExpect(status().isNotFound());
        mvc.perform(put(url).header("Authorization", other.bearer()).header("If-Match", "\"4\"").contentType(MediaType.APPLICATION_JSON).content(change("OPEN", "HIGH", null, null))).andExpect(status().isNotFound());
        mvc.perform(post(url + "/notes").header("Authorization", other.bearer()).contentType(MediaType.APPLICATION_JSON).content(noteBody)).andExpect(status().isNotFound());

        // Permissions: an accountant has none.
        String accountant = staff(owner, "ACCOUNTANT");
        mvc.perform(get(URL).header("Authorization", accountant)).andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON).content(open(Uuids.v7(), "X", "Y", "ORDER", "LOW"))).andExpect(status().isForbidden());
        mvc.perform(get(URL).header("Authorization", staff(owner, "PHARMACIST"))).andExpect(status().isOk());
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'CUSTOMER_TICKET'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(6L);
    }
}
