package com.setupsworks.marunthagam.modules.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;
import com.setupsworks.marunthagam.support.Xlsx;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medicine import (/admin/imports?type=items, PLT-16 / ADM-06) on PostgreSQL 17, end to end through the API:
 * upload, the dry run, every row rule, review, approve, partial commit, idempotent approve, re-run, discard, the error
 * file, limits, file sniffing, permissions and cross-tenant isolation. The limits are lowered here (20 rows, 20 KB) so
 * the "too many rows" and "too large" cases stay small. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.imports.max-rows=20",
        "meno.imports.max-file-bytes=20000"
})
@AutoConfigureMockMvc
class ImportItemsIntegrationTest {

    private static final String URL = "/api/v1/imports";
    private static final String HEADER = "Medicine name,Code,Brand,Manufacturer,Schedule,Pack type,Pack quantity,"
            + "Pack label,HSN code,Rx required,Shelf";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminSql admin;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    // ------------------------------------------------------------------ the whole flow, every rule

    @Test
    void missingManufacturersAreListedForReviewAndCreatedOnApproval() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impmiss", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "impmiss2", "items-terms");
        addManufacturer(owner, "Sleepy Pharma", false);
        addManufacturer(other, "New Pharma", true); // another business's does not count
        String csv = String.join("\n", "Medicine name,Manufacturer",
                "One Tablet,New Pharma",
                "Two Tablet,new  pharma",
                "Three Tablet,Second Maker",
                "Four Tablet,Sleepy Pharma");

        // Off (the default): unknown manufacturers are row errors, as before.
        UUID strict = upload(owner, "items", "strict.csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        awaitStatus(owner, strict, "VALIDATED");
        call(get(URL + "/" + strict), owner).andExpect(jsonPath("$.validRows").value(0))
                .andExpect(jsonPath("$.createMissing").value(false)).andExpect(jsonPath("$.newMasters").isEmpty());

        // On: listed once per name with the rows asking, nothing created yet.
        String res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(URL)
                .file(csvFile("make.csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8))).param("type", "items")
                .param("createMissing", "true").header("Authorization", owner.bearer()))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        UUID job = UUID.fromString(com.jayway.jsonpath.JsonPath.read(res, "$.id"));
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.errorRows").value(1)) // the inactive one stays an error
                .andExpect(jsonPath("$.newMasters.length()").value(2))
                .andExpect(jsonPath("$.newMasters[0].kind").value("MANUFACTURER"))
                .andExpect(jsonPath("$.newMasters[0].name").value("New Pharma"))
                .andExpect(jsonPath("$.newMasters[0].rows").value(2))
                .andExpect(jsonPath("$.newMasters[1].name").value("Second Maker"));
        assertThat(count(owner, "select count(*) from manufacturer")).isEqualTo(1);

        approve(owner, job);
        awaitStatus(owner, job, "COMPLETED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.createdRows").value(3));
        assertThat(count(owner, "select count(*) from manufacturer")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from item i join manufacturer m on m.id = i.manufacturer_id"
                + " where m.name = 'New Pharma'")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'MANUFACTURER' and action = 'CREATE'"))
                .isEqualTo(2);
        assertThat(count(other, "select count(*) from manufacturer")).isEqualTo(1);
    }

    @Test
    void checkReviewApproveWithEveryRowRule() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impowner", "items-terms");
        addManufacturer(owner, "Acme Labs", true);
        addManufacturer(owner, "Sleepy Pharma", false);
        addItem(owner, "EXIST1", "Existing Syrup", null, null, null);
        addItem(owner, null, "Existing Cream", "Tube", "1", null);

        // The type list: columns, limits, permission, and that this person may use it.
        call(get(URL + "/types"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[1].type").value("items")).andExpect(jsonPath("$[1].label").value("Medicines"))
                .andExpect(jsonPath("$[1].permission").value("catalog.item.manage"))
                .andExpect(jsonPath("$[1].allowed").value(true)).andExpect(jsonPath("$[1].maxRows").value(20))
                .andExpect(jsonPath("$[1].maxFileBytes").value(20000))
                .andExpect(jsonPath("$[1].columns[0].key").value("name"))
                .andExpect(jsonPath("$[1].columns[0].required").value(true))
                .andExpect(jsonPath("$[1].columns[1].required").value(false));
        String template = call(get(URL + "/types/items/template"), owner).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andReturn().getResponse().getContentAsString();
        assertThat(template).startsWith("Medicine name,Code,Print name,Brand,Generic name,Composition,Manufacturer,");
        assertThat(template.split("\r\n")).hasSize(2);
        call(get(URL + "/types/nothing/template"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IMPORTS_TYPE_UNKNOWN"));

        // Row numbers are the file's lines (header = 1). Row 10 is empty, so it is skipped.
        String csv = String.join("\n", HEADER,
                "Alpha Tablet,ALPHA1,Alphacet,Acme Labs,h,Strip,10,10 tablets,3004,Yes,A1",   // 2 valid
                "Beta Syrup,,,,,Bottle,100,,,,A1",                                              // 3 valid
                ",NONAME,,,,,,,,,",                                                             // 4 name missing
                "Delta,,,,Z9,,,,12345,,",                                                       // 5 schedule + HSN
                "Alpha Again,alpha1,,,,,,,,,",                                                  // 6 code twice in file
                "Taken,exist1,,,,,,,,,",                                                        // 7 code exists
                "existing  cream,,,,,tube,1,,,,",                                               // 8 name + pack exists
                "Nobody's Tonic,,,Nobody Ltd,,,,,,,",                                           // 9 unknown manufacturer
                ",,,,,,,,,,",                                                                   // 10 empty
                "=SUM(1+1),,,,,,,,ab,,",                                                        // 11 formula + bad HSN
                "beta   syrup,,,,,bottle,100,,,,",                                              // 12 same as row 3
                "Zero Pack,,,,,Strip,0,,,,",                                                    // 13 pack quantity 0
                "Letters Pack,,,,,Strip,abc,,,,",                                               // 14 pack quantity text
                "Maybe Rx,,,,,,,,,maybe,",                                                      // 15 Rx unreadable
                "Gamma Drops,,,Sleepy Pharma,,,,,,,",                                           // 16 manufacturer inactive
                "Omega -5 Drops,OMEGA5,,,,,,,,,");                                              // 17 valid
        UUID job = upload(owner, "items", "medicines.csv", csv.getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, job, "VALIDATED");

        call(get(URL + "/" + job), owner).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("items"))
                .andExpect(jsonPath("$.typeLabel").value("Medicines"))
                .andExpect(jsonPath("$.originalName").value("medicines.csv"))
                .andExpect(jsonPath("$.totalRows").value(15)).andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.errorRows").value(12)).andExpect(jsonPath("$.createdRows").value(0))
                .andExpect(jsonPath("$.warnings.length()").value(2))
                .andExpect(jsonPath("$.warnings[0]").value("Ignored columns: Shelf."))
                .andExpect(jsonPath("$.warnings[1]").value("1 empty row(s) were skipped."))
                .andExpect(jsonPath("$.startedAt").exists()).andExpect(jsonPath("$.finishedAt").doesNotExist());
        // Nothing was written to the masters by the dry run.
        assertThat(count(owner, "select count(*) from item where name in ('Alpha Tablet', 'Beta Syrup')")).isZero();

        // Rows: every error row with all its problems at once.
        String errors = call(get(URL + "/" + job + "/rows?status=ERROR&size=50"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(12)).andReturn().getResponse().getContentAsString();
        assertThat(errorsOf(errors, 4)).containsExactly("name:NOT_BLANK");
        assertThat(errorsOf(errors, 5)).containsExactly("hsnCode:PATTERN", "schedule:CATALOG_SCHEDULE_UNKNOWN");
        assertThat(errorsOf(errors, 6)).containsExactly("code:IMPORTS_DUPLICATE_IN_FILE");
        assertThat(errorsOf(errors, 7)).containsExactly("code:CATALOG_ITEM_CODE_TAKEN");
        assertThat(errorsOf(errors, 8)).containsExactly("name:CATALOG_ITEM_DUPLICATE");
        assertThat(errorsOf(errors, 9)).containsExactly("manufacturerName:CATALOG_MANUFACTURER_UNKNOWN");
        assertThat(errorsOf(errors, 11)).containsExactly("hsnCode:PATTERN");
        assertThat(errorsOf(errors, 12)).containsExactly("name:IMPORTS_DUPLICATE_IN_FILE");
        assertThat(errorsOf(errors, 13)).containsExactly("packQuantity:CATALOG_PACK_QUANTITY_INVALID");
        assertThat(errorsOf(errors, 14)).containsExactly("packQuantity:PATTERN");
        assertThat(errorsOf(errors, 15)).containsExactly("rxRequired:CATALOG_RX_REQUIRED_INVALID");
        assertThat(errorsOf(errors, 16)).containsExactly("manufacturerName:CATALOG_MANUFACTURER_INACTIVE");
        // Same messages as the form, and the duplicate says which row it repeats.
        assertThat((List<String>) JsonPath.read(errors, "$.items[?(@.rowNumber == 5)].errors[*].message"))
                .contains("HSN codes have 4, 6 or 8 digits.", "Choose a schedule from the list.");
        assertThat((List<String>) JsonPath.read(errors, "$.items[?(@.rowNumber == 6)].message"))
                .containsExactly("Same as row 2 in this file.");
        assertThat((List<String>) JsonPath.read(errors, "$.items[?(@.rowNumber == 4)].message"))
                .containsExactly("Medicine name is required.");
        // Paging and the status filter.
        call(get(URL + "/" + job + "/rows?status=ERROR&size=5&page=2"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.items[0].rowNumber").value(15));
        call(get(URL + "/" + job + "/rows?status=VALID"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].values.name").value("Alpha Tablet"))
                .andExpect(jsonPath("$.items[0].values.manufacturerName").value("Acme Labs"));
        call(get(URL + "/" + job + "/rows?size=500"), owner).andExpect(status().isBadRequest());

        // The error file: your columns plus "error"; a cell that looks like a formula gets a leading quote.
        byte[] errorFile = call(get(URL + "/" + job + "/errors"), owner).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("items-import-errors.csv")))
                .andReturn().getResponse().getContentAsByteArray();
        String errorCsv = new String(errorFile, StandardCharsets.UTF_8);
        assertThat(errorCsv).startsWith("﻿Medicine name,Code,Print name,").contains(",error\r\n");
        assertThat(errorCsv).contains("'=SUM(1+1)").doesNotContain(",=SUM(1+1)").doesNotContain("\n=SUM");
        assertThat(errorCsv.split("\r\n")).hasSize(13);

        // Approve needs the version the screen showed.
        call(post(URL + "/" + job + "/approve"), owner).andExpect(status().isPreconditionRequired());
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"999\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        long version = jobVersion(owner, job);
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"" + version + "\""), owner)
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("COMMITTING"));
        awaitStatus(owner, job, "COMPLETED");

        // Partial commit: only the three valid rows became medicines; the error rows were skipped.
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.createdRows").value(3))
                .andExpect(jsonPath("$.validRows").value(3)).andExpect(jsonPath("$.errorRows").value(12))
                .andExpect(jsonPath("$.finishedAt").exists());
        assertThat(count(owner, "select count(*) from item")).isEqualTo(5);
        Map<String, Object> alpha = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForMap("select i.*, m.name as maker from item i left join manufacturer m "
                        + "on m.id = i.manufacturer_id where i.name = 'Alpha Tablet'"));
        assertThat(alpha).containsEntry("code", "ALPHA1").containsEntry("brand", "Alphacet")
                .containsEntry("maker", "Acme Labs").containsEntry("schedule", "H").containsEntry("rx_required", true)
                .containsEntry("hsn_code", "3004").containsEntry("pack_type", "Strip")
                .containsEntry("pack_label", "10 tablets").containsEntry("is_active", true)
                .containsEntry("source", "MANUAL");
        assertThat(((java.math.BigDecimal) alpha.get("pack_quantity")).stripTrailingZeros().toPlainString()).isEqualTo("10");
        assertThat(count(owner, "select count(*) from item where name in ('Beta Syrup', 'Omega -5 Drops')")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from item where name in ('Delta', 'Alpha Again', 'Gamma Drops')")).isZero();
        assertThat(count(owner, "select count(*) from manufacturer")).isEqualTo(2); // none added by the import
        call(get(URL + "/" + job + "/rows?status=CREATED"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].entityId").exists());

        // Approving again is the same answer and creates nothing twice.
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"" + version + "\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.createdRows").value(3));
        assertThat(count(owner, "select count(*) from item")).isEqualTo(5);

        // Audit: each medicine is a normal CREATE ITEM entry; the job has its own trail.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'CREATE'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'IMPORT_JOB' and entity_id = '"
                + job + "'")).isEqualTo(4);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'IMPORT_JOB' and action = 'APPROVE'"))
                .isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'FILE' and action = 'CREATE'"))
                .isEqualTo(1);

        // A completed job can't be discarded; it can be re-run, and the re-run sees everything as already there.
        call(post(URL + "/" + job + "/discard").header("If-Match", "\"" + jobVersion(owner, job) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IMPORTS_STATE_CONFLICT"));

        // The list: newest first, filters.
        call(get(URL + "?type=items&status=COMPLETED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(job.toString()));
        call(get(URL + "?status=FAILED"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?size=500"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?type=Bad-Type"), owner).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ xlsx

    @Test
    void anExcelFileImportsLikeACsv() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impxlsx", "items-terms");
        addManufacturer(owner, "Acme Labs", true);
        byte[] xlsx = Xlsx.of(List.of(
                List.of("name", "code", "manufacturerName", "packQuantity", "hsnCode"),
                List.of("Excel Tablet", "XL1", "acme labs", "#10", "#3004"),
                List.of("Excel Syrup", "XL2", "", "#2.5", ""),
                List.of("", "XL3", "", "", "")));

        UUID job = upload(owner, "items", "stock.xlsx", xlsx);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.validRows").value(2)).andExpect(jsonPath("$.errorRows").value(1));
        call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andExpect(jsonPath("$.items[0].rowNumber").value(4))
                .andExpect(jsonPath("$.items[0].field").value("name"));

        approve(owner, job);
        awaitStatus(owner, job, "COMPLETED");
        Map<String, Object> syrup = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForMap("select pack_quantity, hsn_code from item where code = 'XL2'"));
        assertThat(((java.math.BigDecimal) syrup.get("pack_quantity")).stripTrailingZeros().toPlainString()).isEqualTo("2.5");
        assertThat(count(owner, "select count(*) from item where code = 'XL1' and hsn_code = '3004'")).isEqualTo(1);
        assertThat(stored(owner, "select content_type from stored_file")).isEqualTo(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    // ------------------------------------------------------------------ refused uploads

    @Test
    void uploadsThatCanNeverWorkAreRefusedAtOnceAndKeepNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "imprefuse", "items-terms");

        // An executable renamed .csv is refused by its content, not its name.
        byte[] exe = { 'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0 };
        uploadRaw(owner, "items", "medicines.csv", "text/csv", exe).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILES_TYPE_NOT_ALLOWED"));
        // A zip renamed .xlsx too.
        uploadRaw(owner, "items", "medicines.xlsx", "application/vnd.ms-excel", Xlsx.plainZip())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILES_TYPE_NOT_ALLOWED"));
        // Too large (limit 20,000 bytes here), checked before the content.
        uploadRaw(owner, "items", "big.csv", "text/csv", (HEADER + "\n" + "x".repeat(25_000)).getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILES_TOO_LARGE"));
        // More rows than the limit (20).
        StringBuilder many = new StringBuilder("name\n");
        for (int i = 1; i <= 21; i++) {
            many.append("Medicine ").append(i).append('\n');
        }
        uploadRaw(owner, "items", "many.csv", "text/csv", many.toString().getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_TOO_MANY_ROWS"));
        // Exactly the limit is fine.
        many.setLength(0);
        many.append("name\n");
        for (int i = 1; i <= 20; i++) {
            many.append("Medicine ").append(i).append('\n');
        }
        UUID twenty = upload(owner, "items", "twenty.csv", many.toString().getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, twenty, "VALIDATED");
        // A required column is missing; a header with no rows; nothing at all; an unknown type; no file.
        uploadRaw(owner, "items", "a.csv", "text/csv", "code,brand\nA1,X\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_COLUMNS_MISSING"))
                .andExpect(jsonPath("$.columns[0]").value("Medicine name"));
        uploadRaw(owner, "items", "b.csv", "text/csv", "name,code\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_FILE_EMPTY"));
        uploadRaw(owner, "items", "c.csv", "text/csv", "name,Medicine name\nA,B\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_COLUMN_DUPLICATED"));
        uploadRaw(owner, "doctors", "d.csv", "text/csv", "name\nA\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_TYPE_UNKNOWN"));
        uploadRaw(owner, "Bad Type!", "d.csv", "text/csv", "name\nA\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest());
        call(multipart(URL).param("type", "items"), owner).andExpect(status().isBadRequest());

        // The refused uploads left no file and no job behind; only the accepted one exists.
        assertThat(count(owner, "select count(*) from stored_file")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from import_job")).isEqualTo(1);
    }

    // ------------------------------------------------------------------ lifecycle

    @Test
    void discardRerunAndStateRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "implife", "items-terms");
        String csv = "name,code,manufacturer\nLate Maker Tablet,LM1,Late Maker\nPlain Tablet,LM2,\n";

        UUID first = upload(owner, "items", "late.csv", csv.getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, first, "VALIDATED");
        call(get(URL + "/" + first), owner).andExpect(jsonPath("$.validRows").value(1)).andExpect(jsonPath("$.errorRows").value(1));
        call(get(URL + "/" + first + "/rows?status=ERROR"), owner)
                .andExpect(jsonPath("$.items[0].code").value("CATALOG_MANUFACTURER_UNKNOWN"));

        // The manufacturer is added after the check; re-run the same stored file as a new job.
        addManufacturer(owner, "Late Maker", true);
        String rerun = call(post(URL + "/" + first + "/rerun"), owner).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.rerunOf").value(first.toString())).andExpect(jsonPath("$.status").value("UPLOADED"))
                .andReturn().getResponse().getContentAsString();
        UUID second = UUID.fromString(JsonPath.read(rerun, "$.id"));
        awaitStatus(owner, second, "VALIDATED");
        call(get(URL + "/" + second), owner).andExpect(jsonPath("$.validRows").value(2)).andExpect(jsonPath("$.errorRows").value(0))
                .andExpect(jsonPath("$.originalName").value("late.csv"));
        assertThat(count(owner, "select count(*) from stored_file")).isEqualTo(1); // the file is shared, not copied
        call(get(URL + "/" + second + "/errors"), owner).andExpect(status().isOk());

        // Discard the first (needs If-Match); doing it again is the same answer; a discarded job can't be approved.
        call(post(URL + "/" + first + "/discard"), owner).andExpect(status().isPreconditionRequired());
        call(post(URL + "/" + first + "/discard").header("If-Match", "\"999\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(URL + "/" + first + "/discard").header("If-Match", "\"" + jobVersion(owner, first) + "\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISCARDED"))
                .andExpect(jsonPath("$.finishedAt").exists());
        call(post(URL + "/" + first + "/discard").header("If-Match", "\"1\""), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISCARDED"));
        call(post(URL + "/" + first + "/approve").header("If-Match", "\"" + jobVersion(owner, first) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IMPORTS_STATE_CONFLICT"))
                .andExpect(jsonPath("$.jobStatus").value("DISCARDED"));
        assertThat(count(owner, "select count(*) from item")).isZero();

        // Approve the re-run: both rows are created now.
        approve(owner, second);
        awaitStatus(owner, second, "COMPLETED");
        assertThat(count(owner, "select count(*) from item")).isEqualTo(2);

        // A job with nothing valid can't be approved.
        UUID bad = upload(owner, "items", "bad.csv", "name,code\n,X\n".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, bad, "VALIDATED");
        call(post(URL + "/" + bad + "/approve").header("If-Match", "\"" + jobVersion(owner, bad) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IMPORTS_NO_VALID_ROWS"));
        // Unknown job.
        call(post(URL + "/" + UUID.randomUUID() + "/approve").header("If-Match", "\"0\""), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORTS_JOB_NOT_FOUND"));
        call(get(URL + "/not-a-uuid"), owner).andExpect(status().isBadRequest());
        // The jobs list shows the three, newest first.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].id").value(bad.toString()))
                .andExpect(jsonPath("$.items[2].id").value(first.toString()));
    }

    @Test
    void aRowThatBecameADuplicateAfterTheCheckIsSkippedNotACrash() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impraced", "items-terms");
        UUID job = upload(owner, "items", "race.csv",
                "name,code\nRace One,R1\nRace Two,R2\nRace Three,R3\n".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(3));

        addItem(owner, "r2", "Added By Hand", null, null, null); // someone adds the code while the job waits
        approve(owner, job);
        awaitStatus(owner, job, "COMPLETED");

        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.createdRows").value(2))
                .andExpect(jsonPath("$.errorRows").value(1)).andExpect(jsonPath("$.validRows").value(2));
        call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andExpect(jsonPath("$.items[0].rowNumber").value(3))
                .andExpect(jsonPath("$.items[0].code").value("CATALOG_ITEM_CODE_TAKEN"));
        assertThat(count(owner, "select count(*) from item")).isEqualTo(3); // Added By Hand + R1 + R3
    }

    @Test
    void theCommitIsOneTransactionAndAFailureLeavesNothingBehind() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impatomic", "items-terms");
        UUID job = upload(owner, "items", "boom.csv",
                "name,code\nFine One,F1\nBoom Tablet,F2\nFine Two,F3\n".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, job, "VALIDATED");

        // A database failure on the second medicine (not a duplicate): the first one must not survive it.
        admin.jdbc().execute("""
                create or replace function test_import_boom() returns trigger language plpgsql as $$
                begin if new.name = 'Boom Tablet' then raise exception 'boom'; end if; return new; end $$""");
        admin.jdbc().execute("create trigger test_import_boom before insert on item for each row "
                + "execute function test_import_boom()");
        try {
            approve(owner, job);
            awaitStatus(owner, job, "FAILED");
        } finally {
            admin.jdbc().execute("drop trigger test_import_boom on item");
            admin.jdbc().execute("drop function test_import_boom()");
        }
        assertThat(count(owner, "select count(*) from item")).isZero();
        assertThat(count(owner, "select count(*) from import_row where status = 'CREATED'")).isZero();
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM'")).isZero();
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Something went wrong")))
                .andExpect(jsonPath("$.finishedAt").exists()).andExpect(jsonPath("$.createdRows").value(0));
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"" + jobVersion(owner, job) + "\""), owner)
                .andExpect(status().isConflict());

        // Run it again as a new job (the fault is gone): all three are created.
        UUID again = UUID.fromString(JsonPath.read(call(post(URL + "/" + job + "/rerun"), owner)
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString(), "$.id"));
        awaitStatus(owner, again, "VALIDATED");
        approve(owner, again);
        awaitStatus(owner, again, "COMPLETED");
        assertThat(count(owner, "select count(*) from item")).isEqualTo(3);
        // A FAILED job can be discarded.
        call(post(URL + "/" + job + "/discard").header("If-Match", "\"" + jobVersion(owner, job) + "\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISCARDED"));
    }

    // ------------------------------------------------------------------ permissions and tenants

    @Test
    void permissionsPerActionAndPerType() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "imperm", "items-terms");
        byte[] file = "name\nPerm Tablet\n".getBytes(StandardCharsets.UTF_8);
        UUID job = upload(owner, "items", "perm.csv", file);
        awaitStatus(owner, job, "VALIDATED");

        // A billing operator has neither imports permission.
        String billing = staffBearer(owner, "BILLING_OPERATOR");
        mvc.perform(get(URL + "/types").header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + job).header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + job + "/rows").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + job + "/errors").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/types/items/template").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + job + "/approve").header("Authorization", billing).header("If-Match", "\"1\""))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + job + "/discard").header("Authorization", billing).header("If-Match", "\"1\""))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + job + "/rerun").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(multipart(URL).file(csvFile("p.csv", file)).param("type", "items").header("Authorization", billing))
                .andExpect(status().isForbidden());

        // The temporary ADMIN role may see imports but has no medicine permission, so it can't add medicines.
        String admin = staffBearer(owner, "ADMIN");
        mvc.perform(get(URL).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get(URL + "/types").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].allowed").value(false));
        mvc.perform(multipart(URL).file(csvFile("p.csv", file)).param("type", "items").header("Authorization", admin))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + job + "/approve").header("Authorization", admin)
                .header("If-Match", "\"" + jobVersion(owner, job) + "\"")).andExpect(status().isForbidden());

        // An inventory manager has both and can upload and approve.
        String inventory = staffBearer(owner, "INVENTORY_MANAGER");
        MockMultipartFile f = csvFile("im.csv", "name\nInventory Tablet\n".getBytes(StandardCharsets.UTF_8));
        String res = mvc.perform(multipart(URL).file(f).param("type", "items").header("Authorization", inventory))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        UUID imJob = UUID.fromString(JsonPath.read(res, "$.id"));
        awaitStatus(owner, imJob, "VALIDATED");
        mvc.perform(post(URL + "/" + imJob + "/approve").header("Authorization", inventory)
                .header("If-Match", "\"" + jobVersion(owner, imJob) + "\"")).andExpect(status().isAccepted());
        awaitStatus(owner, imJob, "COMPLETED");
        // The audit entry names the person who approved it, not a system user.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and user_id is not null"))
                .isEqualTo(1);
    }

    @Test
    void anotherBusinessSeesNoneOfItAndCanChangeNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "impa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "impb", "items-terms");
        UUID job = upload(a, "items", "a.csv", "name,code\nA Tablet,A1\n,A2\n".getBytes(StandardCharsets.UTF_8));
        awaitStatus(a, job, "VALIDATED");
        long version = jobVersion(a, job);

        // Everything about A's job is a 404 for B, never a 403 and never a peek.
        call(get(URL + "/" + job), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORTS_JOB_NOT_FOUND"));
        call(get(URL + "/" + job + "/rows"), b).andExpect(status().isNotFound());
        call(get(URL + "/" + job + "/errors"), b).andExpect(status().isNotFound());
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"" + version + "\""), b).andExpect(status().isNotFound());
        call(post(URL + "/" + job + "/discard").header("If-Match", "\"" + version + "\""), b).andExpect(status().isNotFound());
        call(post(URL + "/" + job + "/rerun"), b).andExpect(status().isNotFound());
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?type=items"), b).andExpect(jsonPath("$.items.length()").value(0));

        // A's job is untouched and B has no medicines from it.
        call(get(URL + "/" + job), a).andExpect(jsonPath("$.status").value("VALIDATED")).andExpect(jsonPath("$.version").value(version));
        assertThat(count(b, "select count(*) from item")).isZero();
        // The stored file and the job rows are invisible to B at the database too (row level security).
        assertThat(count(b, "select count(*) from stored_file")).isZero();
        assertThat(count(b, "select count(*) from import_job")).isZero();
        assertThat(count(b, "select count(*) from import_row")).isZero();
        assertThat(count(a, "select count(*) from stored_file")).isEqualTo(1);
        assertThat(count(a, "select count(*) from import_row")).isEqualTo(2);
        // B importing the same codes is its own business: no clash with A's medicines.
        addItem(a, "SAME", "Same Code Tablet", null, null, null);
        UUID bJob = upload(b, "items", "b.csv", "name,code\nSame Code Tablet,SAME\n".getBytes(StandardCharsets.UTF_8));
        awaitStatus(b, bJob, "VALIDATED");
        call(get(URL + "/" + bJob), b).andExpect(jsonPath("$.validRows").value(1));
    }

    @Test
    void theDatabaseHoldsTheShapeOfJobsRowsAndFiles() throws Exception {
        SignedUp t = CrossTenantSupport.signUp(mvc, "impdb", "items-terms");
        UUID file = UUID.randomUUID();
        byte[] bytes = "a,b".getBytes(StandardCharsets.UTF_8);
        String insertFile = """
                insert into stored_file (id, tenant_id, purpose, original_name, content_type, size_bytes, sha256,
                                         content, created_at, updated_at)
                values (?, ?, ?, 'f.csv', 'text/csv', ?, ?, ?, now(), now())""";
        inTenant(t, () -> jdbc.update(insertFile, file, t.tenantId(), "IMPORT", 3, "a".repeat(64), bytes));
        // The size must match the bytes; the hash must be a hash; the purpose upper snake case.
        assertRefused(t, insertFile, UUID.randomUUID(), t.tenantId(), "IMPORT", 99, "a".repeat(64), bytes);
        assertRefused(t, insertFile, UUID.randomUUID(), t.tenantId(), "IMPORT", 3, "xyz", bytes);
        assertRefused(t, insertFile, UUID.randomUUID(), t.tenantId(), "import", 3, "a".repeat(64), bytes);
        // Another business's id can't be used as the tenant of a row (row level security).
        assertRefused(t, insertFile, UUID.randomUUID(), UUID.randomUUID(), "IMPORT", 3, "a".repeat(64), bytes);

        String insertJob = """
                insert into import_job (id, tenant_id, type, status, file_id, original_name, total_rows, valid_rows,
                                        error_rows, finished_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'f.csv', ?, ?, ?, ?, now(), now())""";
        UUID ok = UUID.randomUUID();
        inTenant(t, () -> jdbc.update(insertJob, ok, t.tenantId(), "items", "VALIDATED", file, 2, 1, 1, null));
        // Unknown status, valid + errors above the total, COMPLETED without a finish time, a type that isn't a code,
        // a file that isn't this tenant's.
        assertRefused(t, insertJob, UUID.randomUUID(), t.tenantId(), "items", "BOGUS", file, 0, 0, 0, null);
        assertRefused(t, insertJob, UUID.randomUUID(), t.tenantId(), "items", "VALIDATED", file, 2, 2, 1, null);
        assertRefused(t, insertJob, UUID.randomUUID(), t.tenantId(), "items", "COMPLETED", file, 1, 1, 0, null);
        assertRefused(t, insertJob, UUID.randomUUID(), t.tenantId(), "Items!", "UPLOADED", file, 0, 0, 0, null);
        assertRefused(t, insertJob, UUID.randomUUID(), t.tenantId(), "items", "UPLOADED", UUID.randomUUID(), 0, 0, 0, null);

        String insertRow = """
                insert into import_row (id, tenant_id, job_id, row_number, status, raw_values, error_code, error_message,
                                        entity_id, created_at, updated_at)
                values (?, ?, ?, ?, ?, cast('{}' as jsonb), ?, ?, ?, now(), now())""";
        inTenant(t, () -> jdbc.update(insertRow, UUID.randomUUID(), t.tenantId(), ok, 2, "VALID", null, null, null));
        // An ERROR row needs its error; a VALID row can't carry one; CREATED needs its record; row 1 is the header;
        // a row number repeats in one job.
        assertRefused(t, insertRow, UUID.randomUUID(), t.tenantId(), ok, 3, "ERROR", null, null, null);
        assertRefused(t, insertRow, UUID.randomUUID(), t.tenantId(), ok, 3, "VALID", "X", "x", null);
        assertRefused(t, insertRow, UUID.randomUUID(), t.tenantId(), ok, 3, "CREATED", null, null, null);
        assertRefused(t, insertRow, UUID.randomUUID(), t.tenantId(), ok, 1, "VALID", null, null, null);
        assertRefused(t, insertRow, UUID.randomUUID(), t.tenantId(), ok, 2, "VALID", null, null, null);
    }

    // ------------------------------------------------------------------ helpers

    private void inTenant(SignedUp who, java.util.function.Supplier<Object> work) {
        TenantContext.callAs(who.tenantId(), who.userId(), work);
    }

    private void assertRefused(SignedUp who, String sql, Object... args) {
        assertThatThrownBy(() -> inTenant(who, () -> jdbc.update(sql, args))).isInstanceOf(Exception.class);
    }

    private static List<String> errorsOf(String page, int rowNumber) {
        List<Map<String, String>> errors = JsonPath.read(page, "$.items[?(@.rowNumber == " + rowNumber + ")].errors[*]");
        return errors.stream().map(e -> e.get("field") + ":" + e.get("code")).sorted().toList();
    }

    private static MockMultipartFile csvFile(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "text/csv", bytes);
    }

    private ResultActions uploadRaw(SignedUp who, String type, String name, String contentType, byte[] bytes) throws Exception {
        return call(multipart(URL).file(new MockMultipartFile("file", name, contentType, bytes)).param("type", type), who);
    }

    /** Uploads and expects 202 with an UPLOADED job (or one already being checked). */
    private UUID upload(SignedUp who, String type, String name, byte[] bytes) throws Exception {
        String res = uploadRaw(who, type, name, "application/octet-stream", bytes).andExpect(status().isAccepted())
                .andExpect(header().exists("ETag")).andExpect(jsonPath("$.status").value("UPLOADED"))
                .andExpect(jsonPath("$.originalName").value(name)).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private void approve(SignedUp who, UUID job) throws Exception {
        call(post(URL + "/" + job + "/approve").header("If-Match", "\"" + jobVersion(who, job) + "\""), who)
                .andExpect(status().isAccepted());
    }

    private long jobVersion(SignedUp who, UUID job) throws Exception {
        String etag = call(get(URL + "/" + job), who).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        return Long.parseLong(etag.replace("\"", ""));
    }

    /** Polls the job until it has this status (the checking and the creating run on a worker thread). */
    private void awaitStatus(SignedUp who, UUID job, String wanted) throws Exception {
        String last = null;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            String body = call(get(URL + "/" + job), who).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            last = JsonPath.read(body, "$.status");
            if (wanted.equals(last)) {
                return;
            }
            if (("FAILED".equals(last) || "DISCARDED".equals(last)) && !wanted.equals(last)) {
                break;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Job " + job + " is " + last + ", expected " + wanted);
    }

    private ResultActions call(MockMultipartHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private void addManufacturer(SignedUp who, String name, boolean active) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), name, active));
    }

    private void addItem(SignedUp who, String code, String name, String packType, String packQuantity, String packLabel) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, pack_type, pack_quantity, pack_label, created_at, updated_at)
                values (?, ?, ?, ?, ?, cast(? as numeric), ?, now(), now())""", Uuids.v7(), who.tenantId(), code, name,
                packType, packQuantity, packLabel));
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
