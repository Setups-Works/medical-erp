package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medicine export (/api/v1/items/export, CAT-18) on PostgreSQL 17: the file, its header and quoting, the list's
 * filters, the size cap, the audit entry, the permission and cross-tenant isolation. The cap is 6 and the batch 2 here
 * so a small test exercises both. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.catalog.export.max-rows=6",
        "meno.catalog.export.batch-size=2"
})
@AutoConfigureMockMvc
class ItemExportIntegrationTest {

    private static final String URL = "/api/v1/items/export";
    private static final String HEADER = "Medicine name,Code,Print name,Brand,Generic name,Composition,Manufacturer,"
            + "Dosage form,Pack type,Pack quantity,Pack label,Schedule,Rx required,HSN code";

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
    void ownerDownloadsTheFileWithTheImportsHeaderAndEveryValueQuoted() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expone", "items-terms");
        UUID maker = manufacturer(owner, "Alpha, Remedies \"Ltd\"");
        item(owner, "P650", "Paracip 650 Tablet", "Paracetamol (650mg)", maker, "Tablet", "H", true, true);
        item(owner, null, "Line\nBreak Syrup", null, null, "Syrup", null, null, true);
        item(owner, null, "=SUM(A1) Tablet", null, null, null, null, false, true);
        item(owner, null, "Old Tablet", null, null, null, null, null, false);

        MvcResult result = call(get(URL), owner).andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        assertThat(result.getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"medicines-\\d{8}\\.csv\"");
        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        String csv = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        // Active only (the list's default), by name as the database collates it (punctuation is ignored, like the
        // list); the formula-looking name is neutralised.
        assertThat(csv).isEqualTo(HEADER + "\r\n"
                + "\"Line\nBreak Syrup\",,,,,,,Syrup,Strip,15,strip of 15 tablets,,,\r\n"
                + "Paracip 650 Tablet,P650,,,,Paracetamol (650mg),\"Alpha, Remedies \"\"Ltd\"\"\",Tablet,Strip,15,"
                + "strip of 15 tablets,H,Yes,\r\n"
                + "'=SUM(A1) Tablet,,,,,,,,Strip,15,strip of 15 tablets,,No,\r\n");

        // The status filter is the list's: ALL includes the inactive one.
        assertThat(rows(call(get(URL + "?status=ALL"), owner))).hasSize(5); // header + 4
    }

    @Test
    void excelHasTheSameColumnsAndRowsAsText() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expxlsx", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "expxlsxtwo", "items-terms");
        item(owner, "00650", "=SUM(A1) Tablet", null, null, "Tablet", "H", true, true);
        item(owner, null, "Bravo Syrup", null, null, "Syrup", null, null, true);
        item(owner, null, "Charlie Syrup", null, null, "Syrup", null, null, true);

        var response = call(get(URL + "?format=XLSX"), owner).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(response.getHeader("Content-Disposition"))
                .matches("attachment; filename=\"medicines-\\d{8}\\.xlsx\"");
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(response.getContentAsByteArray()))) {
            var sheet = book.getSheet("Medicines");
            java.util.List<String> header = new java.util.ArrayList<>();
            sheet.getRow(0).forEach(c -> header.add(c.getStringCellValue()));
            assertThat(String.join(",", header)).isEqualTo(HEADER);
            assertThat(sheet.getLastRowNum()).isEqualTo(3);
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int r = 1; r <= 3; r++) {
                names.add(sheet.getRow(r).getCell(0).getStringCellValue());
                if (names.getLast().startsWith("=")) {
                    // Text, not a formula, and the code keeps its zeros.
                    assertThat(sheet.getRow(r).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                    assertThat(sheet.getRow(r).getCell(1).getStringCellValue()).isEqualTo("00650");
                }
            }
            assertThat(names).containsExactlyInAnyOrder("=SUM(A1) Tablet", "Bravo Syrup", "Charlie Syrup");
        }

        var empty = call(get(URL + "?format=XLSX"), other).andExpect(status().isOk()).andReturn().getResponse();
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(empty.getContentAsByteArray()))) {
            assertThat(book.getSheet("Medicines").getLastRowNum()).isZero();
        }
        call(get(URL + "?format=PDF"), owner).andExpect(status().isBadRequest());
        mvc.perform(get(URL + "?format=XLSX").header("Authorization", staffBearer(owner, "PHARMACIST")))
                .andExpect(status().isForbidden());
    }

    @Test
    void theListsFiltersApplyAndABadOneIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "exptwo", "items-terms");
        UUID alpha = manufacturer(owner, "Alpha Remedies Ltd");
        UUID beta = manufacturer(owner, "Beta Labs Pvt Ltd");
        item(owner, null, "Paracip 650 Tablet", "Paracetamol (650mg)", alpha, "Tablet", "H", true, true);
        item(owner, null, "Calpol Kids Suspension", "Paracetamol (120mg/5ml)", beta, "Suspension", "OTC", false, true);
        item(owner, null, "Amoxa 500 Capsule", "Amoxycillin (500mg)", alpha, "Capsule", null, null, true);

        assertThat(rows(call(get(URL + "?q=paracetamol"), owner))).hasSize(3);
        assertThat(rows(call(get(URL + "?manufacturerId=" + alpha), owner))).hasSize(3);
        assertThat(rows(call(get(URL + "?dosageForm=capsule"), owner))).hasSize(2);
        assertThat(rows(call(get(URL + "?schedule=NONE"), owner))).hasSize(2);
        assertThat(rows(call(get(URL + "?schedule=OTC"), owner))).hasSize(2);
        assertThat(rows(call(get(URL + "?q=amoxa&manufacturerId=" + beta), owner))).hasSize(1); // header only
        // Sorted by name (not the list's starts-with-first order), also with a search.
        assertThat(rows(call(get(URL + "?q=paracetamol"), owner)).get(1)).startsWith("Calpol Kids Suspension");

        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));
        call(get(URL + "?schedule=Q"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_UNKNOWN"));
        call(get(URL + "?status=NOPE"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void moreThanTheCapIsRefusedAndExactlyTheCapIsFine() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expcap", "items-terms");
        for (int i = 1; i <= 6; i++) {
            item(owner, null, "Medicine " + i, null, null, null, null, null, true);
        }
        // 6 = the cap, in batches of 2: all of them, none twice.
        assertThat(rows(call(get(URL), owner))).hasSize(7);
        item(owner, null, "Medicine 7", null, null, null, null, null, true);
        call(get(URL), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_EXPORT_TOO_LARGE"));
        // Narrowing the filters gets under it again.
        assertThat(rows(call(get(URL + "?q=medicine 7"), owner))).hasSize(2);
    }

    @Test
    void aDownloadIsAuditedButARefusedOneIsNot() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expaud", "items-terms");
        item(owner, null, "Audit Tablet", null, null, null, null, null, true);
        int before = exportEntries(owner);

        call(get(URL + "?q=audit"), owner).andExpect(status().isOk());
        assertThat(exportEntries(owner)).isEqualTo(before + 1);
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest());
        mvc.perform(get(URL).header("Authorization", staffBearer(owner, "PHARMACIST"))).andExpect(status().isForbidden());
        assertThat(exportEntries(owner)).isEqualTo(before + 1);
    }

    @Test
    void permissionAndAnotherTenantsMedicines() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "expa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "expb", "items-terms");
        UUID maker = manufacturer(a, "Tenant A Pharma");
        item(a, "AONLY", "Tenant A Tablet", null, maker, "Tablet", "OTC", false, true);

        // Tenant B's file has the header and nothing of tenant A's, whatever the filter.
        for (String query : new String[] { "", "?q=tenant", "?manufacturerId=" + maker, "?status=ALL" }) {
            String csv = text(call(get(URL + query), b).andExpect(status().isOk()));
            assertThat(csv).doesNotContain("Tenant A").doesNotContain("AONLY");
            assertThat(csv.lines().toList()).hasSize(1);
        }
        assertThat(text(call(get(URL), a).andExpect(status().isOk()))).contains("Tenant A Tablet");

        mvc.perform(get(URL).header("Authorization", staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private int exportEntries(SignedUp owner) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and action = 'EXPORT' and entity_type = 'ITEM'",
                Integer.class, owner.tenantId()));
    }

    /** Lines of the file after the byte-order mark, a quoted line break counted as part of its line. */
    private java.util.List<String> rows(ResultActions result) throws Exception {
        String csv = text(result.andExpect(status().isOk()));
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String line : csv.split("\r\n")) {
            lines.add(line);
        }
        return lines;
    }

    private static String text(ResultActions result) throws Exception {
        byte[] bytes = result.andReturn().getResponse().getContentAsByteArray();
        return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID manufacturer(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, owner.tenantId(), name));
        return id;
    }

    private void item(SignedUp owner, String code, String name, String composition, UUID manufacturerId,
            String dosageForm, String schedule, Boolean rx, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, composition, manufacturer_id, dosage_form, pack_type,
                                  pack_quantity, pack_label, schedule, rx_required, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'Strip', 15.000, 'strip of 15 tablets', ?, ?, ?, ?, ?)""",
                Uuids.v7(), owner.tenantId(), code, name, composition, manufacturerId, dosageForm, schedule, rx,
                active, now, now));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String json = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(json, "$.accessToken");
    }
}
