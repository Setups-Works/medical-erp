package com.setupsworks.marunthagam.modules.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.gst.Gstin;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Customer import (/admin/imports?type=customers, PLT-16 / ADM-06) on PostgreSQL 17: the generic Import centre running
 * the {@code customers} handler end to end (dry run, row rules, approve, the created customers and their audit
 * entries) and tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=customers-terms"
})
@AutoConfigureMockMvc
class ImportCustomersIntegrationTest {

    private static final String URL = "/api/v1/imports";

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

    private static String gstin(String first14) {
        for (char c : "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()) {
            if (Gstin.hasValidFormat(first14 + c) && Gstin.hasValidCheckCharacter(first14 + c)) {
                return first14 + c;
            }
        }
        throw new IllegalStateException(first14);
    }

    @Test
    void checkApproveAndCreateCustomers() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impcus", "customers-terms");
        String taken = gstin("33AAAAA1111A1Z");
        addParty(owner, "CUSTOMER", "Existing Customer", taken);
        addParty(owner, "SUPPLIER", "Supplier Only Name", null);

        call(get(URL + "/types"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'customers')].label").value("Customers"))
                .andExpect(jsonPath("$[?(@.type == 'customers')].permission").value("party.customer.create"))
                .andExpect(jsonPath("$[?(@.type == 'customers')].allowed").value(true));
        String template = call(get(URL + "/types/customers/template"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(template).startsWith("Customer name,Code,Print name,Type,GSTIN,State code,Phone,Credit days");

        String csv = String.join("\n", "Customer name,Code,Type,GSTIN,State code,Phone,Credit days",
                "Alpha Patient,A1,,," + "," + "9876543210,",                                   // 2 valid customer (empty type)
                "Beta Wholesale,,retailer," + gstin("33BBBBB2222B1Z") + ",,,30",              // 3 valid retailer, state from GSTIN
                "Alpha Patient,,Retailer,,,,",                                                 // 4 same name, other type: valid
                "existing  customer,,,,,,",                                                    // 5 name exists as customer
                "Existing Customer,,Retailer," + taken + ",,,",                                // 6 same GSTIN, other type: valid
                "Delta,,Customer," + taken + ",,,",                                            // 7 GSTIN exists as customer
                "Epsilon,E1,Doctor,,,12345,x",                                                 // 8 type, phone, credit days
                "alpha patient,,,,,,",                                                         // 9 same as row 2 in the file
                "Supplier Only Name,,,,,,");                                                   // 10 a supplier name is no clash
        UUID job = upload(owner, "customers", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.type").value("customers"))
                .andExpect(jsonPath("$.typeLabel").value("Customers")).andExpect(jsonPath("$.totalRows").value(9))
                .andExpect(jsonPath("$.validRows").value(5)).andExpect(jsonPath("$.errorRows").value(4));

        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 5)].errors[*].code"))
                .containsExactly("PARTY_CUSTOMER_NAME_TAKEN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 7)].errors[*].code"))
                .containsExactly("PARTY_CUSTOMER_GSTIN_TAKEN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 8)].errors[*].code"))
                .containsExactlyInAnyOrder("PARTY_TYPE_INVALID", "PATTERN", "PATTERN");
        String errorCsv = call(get(URL + "/" + job + "/errors"), owner).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(errorCsv).contains("A customer with this name already exists.", "Type must be Customer or Retailer.");

        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");

        assertThat(count(owner, "select count(*) from party where party_type = 'CUSTOMER'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from party where party_type = 'RETAILER'")).isEqualTo(3);
        assertThat(stored(owner, "select state_code from party where name = 'Beta Wholesale'")).isEqualTo("33");
        assertThat(count(owner, "select count(*) from party where name = 'Beta Wholesale' and party_type = 'RETAILER'"
                + " and is_active and credit_days = 30")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CUSTOMER' and action = 'CREATE'"))
                .isEqualTo(5);

        // They show in the Customer list with the right type.
        call(get("/api/v1/customers?q=Beta"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].type").value("RETAILER"));
        call(get("/api/v1/customers?type=RETAILER&size=50"), owner).andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void badGstinPhoneAndStateAreRowErrors() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impcusbad", "customers-terms");
        String csv = String.join("\n", "Customer name,GSTIN,State code,Phone",
                "A One,33AAAAA1111A1ZX,,",                                                     // 2 check character
                "B Two,,,12345",                                                               // 3 phone
                "C Three," + gstin("33CCCCC3333C1Z") + ",29,",                                 // 4 state mismatch
                "D Four,,,",                                                                   // 5 no GSTIN: valid
                ",,,9876543210");                                                              // 6 name missing
        UUID job = upload(owner, "customers", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(1))
                .andExpect(jsonPath("$.errorRows").value(4));
        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[*].errors[*].code")).contains("PATTERN",
                "PARTY_STATE_GSTIN_MISMATCH");
    }

    @Test
    void anotherPharmacyNeitherSeesTheJobNorClashesWithTheCustomers() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "impcusa", "customers-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "impcusb", "customers-terms");
        String shared = gstin("33DDDDD4444D1Z");
        addParty(a, "CUSTOMER", "Shared Name", shared);
        UUID job = upload(a, "customers", "Customer name\nOther Name\n");
        awaitStatus(a, job, "VALIDATED");
        call(get(URL + "/" + job), b).andExpect(status().isNotFound());
        call(get(URL + "/" + job + "/rows"), b).andExpect(status().isNotFound());
        // The same name and GSTIN in another pharmacy is its own customer, not a duplicate.
        UUID other = upload(b, "customers", "Customer name,GSTIN\nShared Name," + shared + "\n");
        awaitStatus(b, other, "VALIDATED");
        call(get(URL + "/" + other), b).andExpect(jsonPath("$.validRows").value(1));
        String etag = call(get(URL + "/" + other), b).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + other + "/approve").header("If-Match", etag), b).andExpect(status().isAccepted());
        awaitStatus(b, other, "COMPLETED");
        call(get("/api/v1/customers"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/customers"), b).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void uploadNeedsTheCustomerPermissionAndASignIn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impcusperm", "customers-terms");
        byte[] file = "Customer name\nPerm Customer\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile csv = new MockMultipartFile("file", "c.csv", "text/csv", file);
        // No token.
        mvc.perform(multipart(URL).file(csv).param("type", "customers")).andExpect(status().isUnauthorized());
        // Billing operator: no imports permission. Inventory manager and admin: imports yes, party.customer.create no.
        for (String role : new String[] { "BILLING_OPERATOR", "INVENTORY_MANAGER", "ADMIN" }) {
            String bearer = staffBearer(owner, role);
            mvc.perform(multipart(URL).file(csv).param("type", "customers").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        call(get(URL + "/types"), owner).andExpect(jsonPath("$[?(@.type == 'customers')].allowed").value(true));
        mvc.perform(get(URL + "/types").header("Authorization", staffBearer(owner, "INVENTORY_MANAGER")))
                .andExpect(jsonPath("$[?(@.type == 'customers')].allowed").value(false));
        assertThat(count(owner, "select count(*) from party")).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private UUID upload(SignedUp who, String type, String csv) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "customers.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        String res = mvc.perform(multipart(URL).file(file).param("type", type).header("Authorization", who.bearer()))
                .andExpect(status().isAccepted()).andExpect(header().exists("ETag")).andReturn().getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private void awaitStatus(SignedUp who, UUID job, String wanted) throws Exception {
        String last = null;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            String body = call(get(URL + "/" + job), who).andReturn().getResponse().getContentAsString();
            last = JsonPath.read(body, "$.status");
            if (wanted.equals(last)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Job " + job + " is " + last + ", expected " + wanted);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String stored(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class));
    }

    private void addParty(SignedUp who, String type, String name, String gstin) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, gstin, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), type, name, gstin));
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
