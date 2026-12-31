package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end integration tests for PLT-32 Excel import templates: list metadata, download workbook,
 * validate upload by row number, re-download failed rows only, and cross-tenant 404 isolation.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=imp-terms"
})
@AutoConfigureMockMvc
class ImportTemplatesIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void listsDownloadsValidatesAndIsolatesAcrossTenants() throws Exception {
        SignedUp tenantA = CrossTenantSupport.signUp(mvc, "imp-a", "imp-terms");
        SignedUp tenantB = CrossTenantSupport.signUp(mvc, "imp-b", "imp-terms");

        mvc.perform(get("/api/v1/imports/templates")).andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/imports/templates").header("Authorization", tenantA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templates[0].code").value("ITEMS"))
                .andExpect(jsonPath("$.templates[?(@.code == 'SUPPLIERS')].columns[?(@.key == 'stateCode')].options[0].code")
                        .exists());

        byte[] downloaded = mvc.perform(get("/api/v1/imports/templates/ITEMS/download")
                        .header("Authorization", tenantA.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("meno-items-template.xlsx")))
                .andReturn().getResponse().getContentAsByteArray();

        byte[] filled;
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(downloaded));
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheet("Medicines");
            Row bad = sheet.getRow(2);
            bad.getCell(0).setCellValue("Broken Medicine");
            bad.getCell(12).setCellValue("12"); // invalid HSN
            bad.getCell(13).setCellValue("0"); // MRP <= 0
            wb.write(out);
            filled = out.toByteArray();
        }

        String validateJson = mvc.perform(multipart("/api/v1/imports/templates/ITEMS/validate")
                        .file(new MockMultipartFile("file", "items.xlsx",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", filled))
                        .header("Authorization", tenantA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(jsonPath("$.failedRowsDownloadAvailable").value(true))
                .andExpect(jsonPath("$.errors[0].rowNumber").value(3))
                .andReturn().getResponse().getContentAsString();

        String jobId = JsonPath.read(validateJson, "$.jobId");

        byte[] failedBook = mvc.perform(get("/api/v1/imports/jobs/" + jobId + "/failed-rows")
                        .header("Authorization", tenantA.bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(failedBook))) {
            assertThat(wb.getSheet("Medicines").getLastRowNum()).isEqualTo(2);
        }

        // Cross-tenant isolation: tenant B must receive 404 for tenant A's job.
        mvc.perform(get("/api/v1/imports/jobs/" + jobId + "/failed-rows")
                        .header("Authorization", tenantB.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_IMPORT_JOB_NOT_FOUND"));
    }
}
