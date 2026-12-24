package com.setupsworks.marunthagam.modules.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Supplier import (/admin/imports?type=suppliers, PLT-16 / ADM-06) on PostgreSQL 17: the generic Import centre running
 * the {@code suppliers} handler end to end (dry run, row rules, approve, the created suppliers and their audit
 * entries) and tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=suppliers-terms"
})
@AutoConfigureMockMvc
class ImportSuppliersIntegrationTest {

    private static final String URL = "/api/v1/imports";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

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
    void checkApproveAndCreateSuppliers() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impsup", "suppliers-terms");
        String taken = gstin("33AAAAA1111A1Z");
        addSupplier(owner, "Existing Traders", taken);

        call(get(URL + "/types"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'suppliers')].label").value("Suppliers"))
                .andExpect(jsonPath("$[?(@.type == 'suppliers')].permission").value("party.supplier.create"))
                .andExpect(jsonPath("$[?(@.type == 'suppliers')].allowed").value(true));
        String template = call(get(URL + "/types/suppliers/template"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(template).startsWith("Supplier name,Code,Print name,GSTIN,State code,Phone,Credit days");

        String csv = String.join("\n", "Supplier name,Code,GSTIN,State code,Phone,Credit days",
                "Alpha Distributors,A1," + gstin("33BBBBB2222B1Z") + ",,9876543210,30",   // 2 valid, state from GSTIN
                "Beta Agencies,,,29,,",                                                        // 3 valid, state only
                "existing  traders,,,,,",                                                      // 4 name exists
                "Gamma,,," + "," + "," + "",                                                   // 5 valid
                "Delta," + "B1," + taken + ",,,",                                              // 6 GSTIN exists
                "Epsilon,E1,,,12345,x",                                                        // 7 phone + credit days
                "alpha distributors,,,,,");                                                    // 8 same as row 2
        UUID job = upload(owner, "suppliers", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.type").value("suppliers"))
                .andExpect(jsonPath("$.typeLabel").value("Suppliers")).andExpect(jsonPath("$.totalRows").value(7))
                .andExpect(jsonPath("$.validRows").value(3)).andExpect(jsonPath("$.errorRows").value(4));

        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 4)].errors[*].code"))
                .containsExactly("PARTY_SUPPLIER_NAME_TAKEN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 6)].errors[*].code"))
                .containsExactly("PARTY_SUPPLIER_GSTIN_TAKEN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 7)].errors[*].code"))
                .containsExactlyInAnyOrder("PATTERN", "PATTERN");

        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");

        assertThat(count(owner, "select count(*) from party where party_type = 'SUPPLIER'")).isEqualTo(4);
        assertThat(stored(owner, "select state_code from party where name = 'Alpha Distributors'")).isEqualTo("33");
        assertThat(stored(owner, "select state_code from party where name = 'Beta Agencies'")).isEqualTo("29");
        assertThat(count(owner, "select count(*) from party where name = 'Alpha Distributors' and is_active and credit_days = 30"))
                .isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SUPPLIER' and action = 'CREATE'"))
                .isEqualTo(3);
    }

    @Test
    void anotherPharmacyNeitherSeesTheJobNorClashesWithTheSuppliers() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "impsupa", "suppliers-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "impsupb", "suppliers-terms");
        UUID job = upload(a, "suppliers", "Supplier name\nShared Name\n");
        awaitStatus(a, job, "VALIDATED");
        call(get(URL + "/" + job), b).andExpect(status().isNotFound());
        // The same name in another pharmacy is its own supplier, not a duplicate.
        UUID other = upload(b, "suppliers", "Supplier name\nShared Name\n");
        awaitStatus(b, other, "VALIDATED");
        call(get(URL + "/" + other), b).andExpect(jsonPath("$.validRows").value(1));
        assertThat(count(b, "select count(*) from party")).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private UUID upload(SignedUp who, String type, String csv) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "suppliers.csv", "text/csv",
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

    private void addSupplier(SignedUp who, String name, String gstin) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, gstin, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), name, gstin));
    }
}
