package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.ColumnSpec;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.TemplateSpec;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportWorkbookEngine;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportWorkbookEngine.LookupEntry;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportWorkbookEngine.ValidationOutcome;

import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** Unit tests for PLT-32 Excel template generation, validation rules, and failed-rows export. */
class ImportWorkbookEngineTest {

    private static Map<String, List<LookupEntry>> sampleLookups() {
        Map<String, List<LookupEntry>> map = new LinkedHashMap<>();
        map.put("product_department", List.of(new LookupEntry("PHARMA", "Pharma"), new LookupEntry("OTC", "OTC")));
        map.put("product_nature", List.of(new LookupEntry("FINISHED_GOODS", "Finished goods")));
        map.put("product_unit", List.of(new LookupEntry("STRIP", "Strip"), new LookupEntry("BOX", "Box")));
        map.put("drug_schedule", List.of(new LookupEntry("OTC", "OTC"), new LookupEntry("H", "Schedule H")));
        map.put("yes_no", List.of(new LookupEntry("YES", "Yes"), new LookupEntry("NO", "No")));
        map.put("vendor_type", List.of(new LookupEntry("DISTRIBUTOR", "Distributor")));
        map.put("customer_type", List.of(new LookupEntry("RETAILER", "Retailer"), new LookupEntry("RETAIL", "Retail")));
        map.put("import_gst_registration_type",
                List.of(new LookupEntry("REGULAR", "Regular"), new LookupEntry("UNREGISTERED", "Unregistered")));
        map.put("msme_category", List.of(new LookupEntry("NOT_APPLICABLE", "Not applicable"), new LookupEntry("MICRO", "Micro")));
        map.put("rate_tax_mode", List.of(new LookupEntry("EXCLUSIVE", "Exclusive")));
        map.put("opening_side", List.of(new LookupEntry("DR", "Debit"), new LookupEntry("CR", "Credit")));
        map.put(ImportTemplateCatalog.STATE_LIST_CODE,
                List.of(new LookupEntry("33", "33 - Tamil Nadu"), new LookupEntry("27", "27 - Maharashtra")));
        return map;
    }

    @Test
    void everyTemplateColumnHasValidTooltipWithin255CharsAndHints() {
        for (TemplateSpec spec : ImportTemplateCatalog.all()) {
            assertThat(spec.columns()).isNotEmpty();
            assertThat(spec.columns().stream().map(ColumnSpec::key).distinct().count())
                    .isEqualTo(spec.columns().size());
            for (ColumnSpec col : spec.columns()) {
                assertThat(col.tooltip()).isNotBlank();
                assertThat(col.tooltip().length()).isLessThanOrEqualTo(ImportTemplateCatalog.MAX_TOOLTIP_LENGTH);
                assertThat(col.hint()).isNotBlank();
            }
        }
    }

    @Test
    void generatedTemplateHasHiddenLockedMasterTabHintsDefaultsTooltipsAndStopValidations() throws Exception {
        TemplateSpec spec = ImportTemplateCatalog.find("ITEMS").orElseThrow();
        byte[] bytes = ImportWorkbookEngine.buildTemplate(spec, sampleLookups());

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            int masterIdx = wb.getSheetIndex(ImportWorkbookEngine.MASTER_DATA_SHEET);
            assertThat(masterIdx).isGreaterThan(0);
            assertThat(wb.getSheetVisibility(masterIdx)).isEqualTo(SheetVisibility.HIDDEN);
            assertThat(wb.getSheetAt(masterIdx).getProtect()).isTrue();

            Sheet data = wb.getSheet(spec.sheetName());
            assertThat(data).isNotNull();
            assertThat(data.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Product Name *");
            assertThat(data.getRow(1).getCell(0).getStringCellValue()).isEqualTo("e.g. Dolo 650 Tablet");
            // Defaults are pre-filled on starter rows (e.g. department = PHARMA, packSize = 10)
            assertThat(data.getRow(2).getCell(3).getStringCellValue()).isEqualTo("PHARMA");
            assertThat(data.getRow(2).getCell(10).getStringCellValue()).isEqualTo("10");

            List<? extends DataValidation> validations = data.getDataValidations();
            assertThat(validations).hasSize(spec.columns().size());
            for (DataValidation dv : validations) {
                assertThat(dv.getShowPromptBox()).isTrue();
                assertThat(dv.getShowErrorBox()).isTrue();
                assertThat(dv.getErrorStyle()).isEqualTo(DataValidation.ErrorStyle.STOP);
                assertThat(dv.getPromptBoxText().length()).isLessThanOrEqualTo(255);
            }
            boolean hasMasterFormula = validations.stream()
                    .anyMatch(v -> v.getValidationConstraint().getFormula1() != null
                            && v.getValidationConstraint().getFormula1().contains(ImportWorkbookEngine.MASTER_DATA_SHEET));
            assertThat(hasMasterFormula).isTrue();
        }
    }

    @Test
    void validatesRowsByNumberAndExportsOnlyFailedRows() throws Exception {
        TemplateSpec spec = ImportTemplateCatalog.find("ITEMS").orElseThrow();
        Map<String, List<LookupEntry>> lookups = sampleLookups();
        byte[] templateBytes = ImportWorkbookEngine.buildTemplate(spec, lookups);

        byte[] uploaded;
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(templateBytes));
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet data = wb.getSheet(spec.sheetName());
            // Row 3 (index 2): completely valid PHARMA item
            Row r3 = data.getRow(2);
            r3.getCell(0).setCellValue("Dolo 650 Tablet");
            r3.getCell(5).setCellValue("Micro Labs");
            r3.getCell(8).setCellValue("Paracetamol 650 mg");
            r3.getCell(12).setCellValue("30049099");
            r3.getCell(13).setCellValue("34.50");
            r3.getCell(14).setCellValue("31.00");

            // Row 4 (index 3): invalid HSN, salesPrice > MRP, and missing salt for PHARMA
            Row r4 = data.getRow(3);
            r4.getCell(0).setCellValue("Bad Item");
            r4.getCell(5).setCellValue("Micro Labs");
            r4.getCell(12).setCellValue("12");
            r4.getCell(13).setCellValue("20.00");
            r4.getCell(14).setCellValue("25.00");

            wb.write(out);
            uploaded = out.toByteArray();
        }

        ValidationOutcome outcome = ImportWorkbookEngine.validateWorkbook(spec, lookups, uploaded);
        assertThat(outcome.totalRows()).isEqualTo(2);
        assertThat(outcome.validRows()).isEqualTo(1);
        assertThat(outcome.failedRows()).hasSize(1);
        assertThat(outcome.failedRows().getFirst().rowNumber()).isEqualTo(4);
        assertThat(outcome.errors()).extracting(e -> e.code())
                .contains("CATALOG_SALT_REQUIRED", "CATALOG_HSN_INVALID", "PRICING_ABOVE_MRP");

        byte[] failedOnly = ImportWorkbookEngine.buildFailedRowsWorkbook(spec, lookups, outcome.failedRows());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(failedOnly))) {
            Sheet data = wb.getSheet(spec.sheetName());
            // Row 0 = header (+ Row Errors), Row 1 = hint, Row 2 = ONLY the failed row ("Bad Item")
            assertThat(data.getLastRowNum()).isEqualTo(2);
            assertThat(data.getRow(0).getCell(spec.columns().size()).getStringCellValue())
                    .isEqualTo(ImportWorkbookEngine.ROW_ERRORS_HEADER);
            assertThat(data.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Bad Item");
            assertThat(data.getRow(2).getCell(spec.columns().size()).getStringCellValue()).contains("HSN");
        }
    }

    @Test
    void validatesSupplierGstinStateAndPanMatching() throws Exception {
        TemplateSpec spec = ImportTemplateCatalog.find("SUPPLIERS").orElseThrow();
        Map<String, List<LookupEntry>> lookups = sampleLookups();
        byte[] templateBytes = ImportWorkbookEngine.buildTemplate(spec, lookups);

        byte[] uploaded;
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(templateBytes));
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet data = wb.getSheet(spec.sheetName());
            Row r3 = data.getRow(2);
            r3.getCell(0).setCellValue("Test Pharma Distributors");
            r3.getCell(5).setCellValue("33ABCDE1234F1Z7"); // valid GSTIN for state 33, PAN ABCDE1234F
            r3.getCell(6).setCellValue("ZZZZZ9999Z"); // mismatched PAN
            r3.getCell(7).setCellValue("Ramesh");
            r3.getCell(8).setCellValue("9876543210");
            r3.getCell(10).setCellValue("14 Anna Salai");
            r3.getCell(11).setCellValue("Chennai");
            r3.getCell(12).setCellValue("600001");
            r3.getCell(13).setCellValue("27"); // mismatched state 27 vs GSTIN 33
            wb.write(out);
            uploaded = out.toByteArray();
        }

        ValidationOutcome outcome = ImportWorkbookEngine.validateWorkbook(spec, lookups, uploaded);
        assertThat(outcome.failedRows()).hasSize(1);
        assertThat(outcome.errors()).extracting(e -> e.code())
                .containsExactlyInAnyOrder("PARTY_GSTIN_STATE_MISMATCH", "PARTY_PAN_MISMATCH");
    }

    @Test
    void rejectsNonXlsxUploads() {
        TemplateSpec spec = ImportTemplateCatalog.find("ITEMS").orElseThrow();
        assertThatThrownBy(() -> ImportWorkbookEngine.validateWorkbook(spec, sampleLookups(), "not-excel".getBytes()))
                .isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TENANCY_IMPORT_FILE_INVALID");
    }
}
