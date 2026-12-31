package com.setupsworks.marunthagam.modules.tenancy.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.tenancy.domain.ImportTemplateJob.FailedRow;
import com.setupsworks.marunthagam.modules.tenancy.domain.ImportTemplateJob.RowError;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.ColumnSpec;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.FieldType;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.TemplateSpec;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationConstraint.OperatorType;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;

/**
 * Generates and validates Excel (.xlsx) import workbooks for PLT-32:
 * grey hint row, cell tooltips (<= 255 chars), column defaults, dropdowns fed from a hidden locked
 * {@code _MasterData} tab, STOP data validation while typing, row-numbered upload errors, and
 * failed-rows-only re-download.
 */
public final class ImportWorkbookEngine {

    public static final String MASTER_DATA_SHEET = "_MasterData";
    public static final String ROW_ERRORS_HEADER = "Row Errors";
    private static final int STARTER_DEFAULT_ROWS = 25;
    private static final int VALIDATION_LAST_ROW = 500;
    private static final String MASTER_SHEET_LOCK = "meno-master-data";
    private static final DateTimeFormatter STRICT_ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE
            .withResolverStyle(ResolverStyle.STRICT);

    private static final Pattern PAN_PATTERN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern PIN_PATTERN = Pattern.compile("^[1-9][0-9]{5}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern HSN_PATTERN = Pattern.compile("^([0-9]{4}|[0-9]{6}|[0-9]{8})$");
    private static final Pattern FSSAI_PATTERN = Pattern.compile("^[0-9]{14}$");
    private static final Pattern UDYAM_PATTERN = Pattern.compile("^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$");
    private static final Pattern IFSC_PATTERN = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");

    public record LookupEntry(String code, String label) {
    }

    public record ValidationOutcome(int totalRows, int validRows, List<RowError> errors, List<FailedRow> failedRows) {
    }

    private ImportWorkbookEngine() {
    }

    /** Generates an empty template with hints, tooltips, defaults, validations, and hidden locked _MasterData. */
    public static byte[] buildTemplate(TemplateSpec spec, Map<String, List<LookupEntry>> lookups) {
        return buildWorkbook(spec, lookups, List.of());
    }

    /** Generates a workbook containing only the failed rows plus a Row Errors column for quick correction. */
    public static byte[] buildFailedRowsWorkbook(TemplateSpec spec, Map<String, List<LookupEntry>> lookups,
            List<FailedRow> failedRows) {
        return buildWorkbook(spec, lookups, failedRows);
    }

    private static byte[] buildWorkbook(TemplateSpec spec, Map<String, List<LookupEntry>> lookups,
            List<FailedRow> failedRows) {
        boolean includeErrorsColumn = !failedRows.isEmpty();
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet dataSheet = wb.createSheet(spec.sheetName());
            Sheet masterSheet = wb.createSheet(MASTER_DATA_SHEET);

            Map<String, String> dropdownFormulas = populateMasterData(masterSheet, spec, lookups);
            int masterIdx = wb.getSheetIndex(masterSheet);
            wb.setSheetVisibility(masterIdx, SheetVisibility.HIDDEN);
            masterSheet.protectSheet(MASTER_SHEET_LOCK);

            DataFormat fmt = wb.createDataFormat();
            CellStyle headerStyle = createHeaderStyle(wb);
            CellStyle hintStyle = createHintStyle(wb);
            CellStyle textInputStyle = createInputStyle(wb, fmt, "@");
            CellStyle errorTextStyle = createErrorStyle(wb);

            dataSheet.createFreezePane(0, 1);

            // Row 1: Headers
            Row headerRow = dataSheet.createRow(0);
            for (int c = 0; c < spec.columns().size(); c++) {
                ColumnSpec col = spec.columns().get(c);
                Cell cell = headerRow.createCell(c);
                cell.setCellValue(col.headerText());
                cell.setCellStyle(headerStyle);
                dataSheet.setColumnWidth(c, columnWidth(col));
                dataSheet.setDefaultColumnStyle(c, textInputStyle);
            }
            if (includeErrorsColumn) {
                int errCol = spec.columns().size();
                Cell cell = headerRow.createCell(errCol);
                cell.setCellValue(ROW_ERRORS_HEADER);
                cell.setCellStyle(headerStyle);
                dataSheet.setColumnWidth(errCol, 48 * 256);
            }

            // Row 2: Grey hint text
            Row hintRow = dataSheet.createRow(1);
            for (int c = 0; c < spec.columns().size(); c++) {
                Cell cell = hintRow.createCell(c);
                cell.setCellValue(spec.columns().get(c).hint());
                cell.setCellStyle(hintStyle);
            }
            if (includeErrorsColumn) {
                Cell cell = hintRow.createCell(spec.columns().size());
                cell.setCellValue("Fix errors in the rows below, then re-upload");
                cell.setCellStyle(hintStyle);
            }

            if (includeErrorsColumn) {
                for (int r = 0; r < failedRows.size(); r++) {
                    FailedRow fr = failedRows.get(r);
                    Row row = dataSheet.createRow(2 + r);
                    for (int c = 0; c < spec.columns().size(); c++) {
                        ColumnSpec col = spec.columns().get(c);
                        Cell cell = row.createCell(c);
                        cell.setCellStyle(textInputStyle);
                        String val = fr.cells().getOrDefault(col.key(), "");
                        if (!val.isBlank()) {
                            cell.setCellValue(val);
                        } else if (col.defaultValue() != null) {
                            cell.setCellValue(col.defaultValue());
                        }
                    }
                    Cell errCell = row.createCell(spec.columns().size());
                    errCell.setCellStyle(errorTextStyle);
                    errCell.setCellValue(String.join("; ", fr.messages()));
                }
            } else {
                // Pre-fill column defaults on starter rows so users have ready-to-edit defaults.
                for (int r = 0; r < STARTER_DEFAULT_ROWS; r++) {
                    Row row = dataSheet.createRow(2 + r);
                    for (int c = 0; c < spec.columns().size(); c++) {
                        ColumnSpec col = spec.columns().get(c);
                        Cell cell = row.createCell(c);
                        cell.setCellStyle(textInputStyle);
                        if (col.defaultValue() != null) {
                            cell.setCellValue(col.defaultValue());
                        }
                    }
                }
            }

            int lastValidationRow = Math.max(VALIDATION_LAST_ROW, 2 + failedRows.size() + 50);
            applyValidationsAndTooltips(dataSheet, spec, dropdownFormulas, lastValidationRow);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build Excel workbook for " + spec.code(), ex);
        }
    }

    private static Map<String, String> populateMasterData(Sheet masterSheet, TemplateSpec spec,
            Map<String, List<LookupEntry>> lookups) {
        Map<String, String> formulas = new LinkedHashMap<>();
        List<String> usedLists = new ArrayList<>();
        for (ColumnSpec col : spec.columns()) {
            if (col.type() == FieldType.DROPDOWN && col.listCode() != null && !usedLists.contains(col.listCode())) {
                usedLists.add(col.listCode());
            }
        }
        Row header = masterSheet.createRow(0);
        for (int colIdx = 0; colIdx < usedLists.size(); colIdx++) {
            String listCode = usedLists.get(colIdx);
            header.createCell(colIdx).setCellValue(listCode);
            List<LookupEntry> entries = lookups.getOrDefault(listCode, List.of());
            for (int r = 0; r < entries.size(); r++) {
                Row row = masterSheet.getRow(r + 1);
                if (row == null) {
                    row = masterSheet.createRow(r + 1);
                }
                row.createCell(colIdx).setCellValue(entries.get(r).code());
            }
            if (!entries.isEmpty()) {
                String colRef = CellReference.convertNumToColString(colIdx);
                int lastRow = entries.size() + 1;
                formulas.put(listCode, "'" + MASTER_DATA_SHEET + "'!$" + colRef + "$2:$" + colRef + "$" + lastRow);
            }
        }
        return formulas;
    }

    private static void applyValidationsAndTooltips(Sheet sheet, TemplateSpec spec,
            Map<String, String> dropdownFormulas, int lastRow) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        for (int c = 0; c < spec.columns().size(); c++) {
            ColumnSpec col = spec.columns().get(c);
            DataValidationConstraint constraint = constraintFor(helper, col, dropdownFormulas);
            if (constraint == null) {
                continue;
            }
            CellRangeAddressList range = new CellRangeAddressList(2, lastRow, c, c);
            DataValidation dv = helper.createValidation(constraint, range);
            dv.setEmptyCellAllowed(!col.required());
            dv.setShowPromptBox(true);
            dv.createPromptBox(clamp(col.label(), 32), clamp(col.tooltip(), ImportTemplateCatalog.MAX_TOOLTIP_LENGTH));
            dv.setShowErrorBox(true);
            dv.setErrorStyle(DataValidation.ErrorStyle.STOP);
            dv.createErrorBox(clamp("Invalid " + col.label(), 32),
                    clamp(col.tooltip(), ImportTemplateCatalog.MAX_TOOLTIP_LENGTH));
            sheet.addValidationData(dv);
        }
    }

    private static DataValidationConstraint constraintFor(DataValidationHelper helper, ColumnSpec col,
            Map<String, String> dropdownFormulas) {
        return switch (col.type()) {
            case DROPDOWN -> {
                String formula = col.listCode() == null ? null : dropdownFormulas.get(col.listCode());
                yield formula != null ? helper.createFormulaListConstraint(formula)
                        : helper.createTextLengthConstraint(OperatorType.BETWEEN, "0", "50");
            }
            case INTEGER -> helper.createIntegerConstraint(OperatorType.BETWEEN,
                    col.minNumber() != null ? col.minNumber().toPlainString() : "0",
                    col.maxNumber() != null ? col.maxNumber().toPlainString() : "9999999");
            case DECIMAL -> helper.createDecimalConstraint(OperatorType.BETWEEN,
                    col.minNumber() != null ? col.minNumber().toPlainString() : "0",
                    col.maxNumber() != null ? col.maxNumber().toPlainString() : "999999999.99");
            case DATE -> helper.createDateConstraint(OperatorType.GREATER_OR_EQUAL, "1900-01-01", null, "yyyy-mm-dd");
            case GSTIN -> helper.createTextLengthConstraint(OperatorType.EQUAL, "15", null);
            case PAN -> helper.createTextLengthConstraint(OperatorType.EQUAL, "10", null);
            case PIN -> helper.createTextLengthConstraint(OperatorType.EQUAL, "6", null);
            case FSSAI -> helper.createTextLengthConstraint(OperatorType.EQUAL, "14", null);
            case IFSC -> helper.createTextLengthConstraint(OperatorType.EQUAL, "11", null);
            case UDYAM -> helper.createTextLengthConstraint(OperatorType.EQUAL, "19", null);
            case HSN -> helper.createTextLengthConstraint(OperatorType.BETWEEN, "4", "8");
            case PHONE -> helper.createTextLengthConstraint(OperatorType.BETWEEN, "10", "13");
            case EMAIL -> helper.createTextLengthConstraint(OperatorType.BETWEEN, "3", "254");
            case TEXT -> helper.createTextLengthConstraint(OperatorType.BETWEEN,
                    String.valueOf(col.minLength() != null ? col.minLength() : 0),
                    String.valueOf(col.maxLength() != null ? col.maxLength() : 250));
        };
    }

    /** Parses and validates an uploaded .xlsx workbook against template + business rules. */
    public static ValidationOutcome validateWorkbook(TemplateSpec spec, Map<String, List<LookupEntry>> lookups,
            byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length < 4 || fileBytes[0] != 'P' || fileBytes[1] != 'K') {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                    "Upload a valid .xlsx Excel workbook generated from a Marunthagam import template.");
        }

        try (InputStream in = new ByteArrayInputStream(fileBytes); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet(spec.sheetName());
            if (sheet == null) {
                sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            }
            if (sheet == null || sheet.getLastRowNum() < 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                        "The workbook has no data sheet. Download the template and try again.");
            }

            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                        "Row 1 headers are missing. Download the template and keep Row 1 intact.");
            }

            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            Map<Integer, ColumnSpec> colByIndex = mapHeaders(headerRow, spec, formatter);
            if (colByIndex.isEmpty()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                        "Could not match the column headers to the " + spec.name() + " template.");
            }

            Map<String, Map<String, String>> lookupResolver = buildLookupResolver(lookups);
            List<RowError> allErrors = new ArrayList<>();
            List<FailedRow> failedRows = new ArrayList<>();
            DuplicateTracker dupes = new DuplicateTracker();
            int totalRows = 0;
            int validRows = 0;

            int lastRowNum = sheet.getLastRowNum();
            for (int r = 1; r <= lastRowNum; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Map<String, String> rawCells = extractRow(row, spec, colByIndex, formatter);
                if (r == 1 && isHintRow(rawCells, spec)) {
                    continue;
                }
                if (!hasUserData(rawCells, spec)) {
                    continue;
                }

                totalRows++;
                int excelRowNumber = r + 1;
                List<RowError> rowErrors = validateRow(excelRowNumber, spec, rawCells, lookupResolver, dupes);
                if (rowErrors.isEmpty()) {
                    validRows++;
                } else {
                    allErrors.addAll(rowErrors);
                    List<String> msgs = rowErrors.stream()
                            .map(e -> e.columnLabel() + ": " + e.message())
                            .toList();
                    failedRows.add(new FailedRow(excelRowNumber, rawCells, msgs));
                }
            }

            if (totalRows == 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_EMPTY",
                        "No data rows found in the workbook. Fill at least one row below the hint row and upload again.");
            }

            return new ValidationOutcome(totalRows, validRows, allErrors, failedRows);
        } catch (MarunthagamException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                    "Could not read this Excel file. Save it as .xlsx from the Marunthagam template and try again.");
        }
    }

    private static Map<Integer, ColumnSpec> mapHeaders(Row headerRow, TemplateSpec spec, DataFormatter formatter) {
        Map<String, ColumnSpec> byNormalizedHeader = new HashMap<>();
        for (ColumnSpec col : spec.columns()) {
            byNormalizedHeader.put(normalizeHeader(col.label()), col);
            byNormalizedHeader.put(normalizeHeader(col.key()), col);
        }
        Map<Integer, ColumnSpec> result = new LinkedHashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String text = formatter.formatCellValue(headerRow.getCell(i));
            ColumnSpec col = byNormalizedHeader.get(normalizeHeader(text));
            if (col != null) {
                result.put(i, col);
            }
        }
        return result;
    }

    private static String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("*", "").trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static Map<String, String> extractRow(Row row, TemplateSpec spec, Map<Integer, ColumnSpec> colByIndex,
            DataFormatter formatter) {
        Map<String, String> values = new LinkedHashMap<>();
        for (ColumnSpec col : spec.columns()) {
            values.put(col.key(), "");
        }
        for (Map.Entry<Integer, ColumnSpec> entry : colByIndex.entrySet()) {
            Cell cell = row.getCell(entry.getKey());
            String val = readCellAsString(cell, entry.getValue(), formatter);
            values.put(entry.getValue().key(), val);
        }
        return values;
    }

    private static String readCellAsString(Cell cell, ColumnSpec col, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        if (col.type() == FieldType.DATE && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate().format(STRICT_ISO_DATE);
        }
        String text = formatter.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    private static boolean isHintRow(Map<String, String> cells, TemplateSpec spec) {
        int matches = 0;
        for (ColumnSpec col : spec.columns()) {
            String val = cells.getOrDefault(col.key(), "");
            if (!val.isBlank() && val.equalsIgnoreCase(col.hint())) {
                matches++;
            }
        }
        return matches >= Math.max(2, spec.columns().size() / 3);
    }

    /** A row counts as user-entered if any non-default column is filled or any default was changed. */
    private static boolean hasUserData(Map<String, String> cells, TemplateSpec spec) {
        for (ColumnSpec col : spec.columns()) {
            String val = cells.getOrDefault(col.key(), "");
            if (col.defaultValue() == null) {
                if (!val.isBlank()) {
                    return true;
                }
            } else if (!val.isBlank() && !val.equalsIgnoreCase(col.defaultValue())) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Map<String, String>> buildLookupResolver(Map<String, List<LookupEntry>> lookups) {
        Map<String, Map<String, String>> resolver = new HashMap<>();
        for (Map.Entry<String, List<LookupEntry>> e : lookups.entrySet()) {
            Map<String, String> map = new HashMap<>();
            for (LookupEntry entry : e.getValue()) {
                map.put(entry.code().toUpperCase(Locale.ROOT), entry.code());
                map.put(entry.label().trim().toUpperCase(Locale.ROOT), entry.code());
            }
            resolver.put(e.getKey(), map);
        }
        return resolver;
    }

    private static List<RowError> validateRow(int rowNum, TemplateSpec spec, Map<String, String> rawCells,
            Map<String, Map<String, String>> lookupResolver, DuplicateTracker dupes) {
        List<RowError> errors = new ArrayList<>();
        Map<String, String> effective = new LinkedHashMap<>();

        for (ColumnSpec col : spec.columns()) {
            String raw = rawCells.getOrDefault(col.key(), "").trim();
            String val = raw.isBlank() && col.defaultValue() != null ? col.defaultValue() : raw;
            effective.put(col.key(), val);

            if (val.isBlank()) {
                if (col.required()) {
                    errors.add(err(rowNum, col, raw, "IMPORT_REQUIRED", col.label() + " is required."));
                }
                continue;
            }
            validateField(rowNum, col, val, effective, lookupResolver, errors);
        }

        validateCrossFieldRules(rowNum, spec, effective, errors, dupes);
        return errors;
    }

    private static void validateField(int rowNum, ColumnSpec col, String val, Map<String, String> effective,
            Map<String, Map<String, String>> lookupResolver, List<RowError> errors) {
        if (containsControlChars(val)) {
            errors.add(err(rowNum, col, val, "IMPORT_CONTROL_CHARS", "Remove control characters."));
            return;
        }
        switch (col.type()) {
            case TEXT -> {
                if (col.maxLength() != null && val.length() > col.maxLength()) {
                    errors.add(err(rowNum, col, val, "IMPORT_MAX_LENGTH",
                            "Keep under " + col.maxLength() + " characters."));
                }
            }
            case DROPDOWN -> {
                Map<String, String> allowed = lookupResolver.getOrDefault(col.listCode(), Map.of());
                String resolved = allowed.get(val.toUpperCase(Locale.ROOT));
                if (resolved == null) {
                    errors.add(err(rowNum, col, val, "IMPORT_INVALID_OPTION",
                            "Pick a valid value from the " + col.label() + " dropdown."));
                } else {
                    effective.put(col.key(), resolved);
                }
            }
            case INTEGER -> {
                try {
                    long n = Long.parseLong(val);
                    BigDecimal bd = BigDecimal.valueOf(n);
                    checkRange(rowNum, col, val, bd, errors);
                } catch (NumberFormatException ex) {
                    errors.add(err(rowNum, col, val, "IMPORT_INTEGER", "Enter a whole number."));
                }
            }
            case DECIMAL -> {
                try {
                    BigDecimal bd = new BigDecimal(val);
                    if (bd.scale() > 2) {
                        errors.add(err(rowNum, col, val, "IMPORT_DECIMALS", "Use at most 2 decimal places."));
                    } else {
                        checkRange(rowNum, col, val, bd, errors);
                    }
                } catch (NumberFormatException ex) {
                    errors.add(err(rowNum, col, val, "IMPORT_DECIMAL", "Enter a valid number."));
                }
            }
            case DATE -> {
                try {
                    LocalDate.parse(val, STRICT_ISO_DATE);
                } catch (DateTimeParseException ex) {
                    errors.add(err(rowNum, col, val, "IMPORT_DATE", "Use YYYY-MM-DD format (e.g. 2028-03-31)."));
                }
            }
            case GSTIN -> {
                String up = val.toUpperCase(Locale.ROOT);
                effective.put(col.key(), up);
                if (!Gstin.hasValidFormat(up)) {
                    errors.add(err(rowNum, col, val, "PARTY_GSTIN_INVALID", "Enter a 15-character GSTIN."));
                } else if (!Gstin.hasValidPan(up)) {
                    errors.add(err(rowNum, col, val, "PARTY_GSTIN_INVALID",
                            "Characters 3-12 of the GSTIN must be a valid PAN."));
                } else if (!Gstin.hasValidCheckCharacter(up)) {
                    errors.add(err(rowNum, col, val, "PARTY_GSTIN_INVALID",
                            "GSTIN check character does not match."));
                }
            }
            case PAN -> {
                String up = val.toUpperCase(Locale.ROOT);
                effective.put(col.key(), up);
                if (!PAN_PATTERN.matcher(up).matches()) {
                    errors.add(err(rowNum, col, val, "PARTY_PAN_INVALID",
                            "Enter a 10-character PAN (e.g. AAAAA0000A)."));
                }
            }
            case PIN -> {
                if (!PIN_PATTERN.matcher(val).matches()) {
                    errors.add(err(rowNum, col, val, "IMPORT_PIN", "Enter a 6-digit PIN not starting with 0."));
                }
            }
            case PHONE -> {
                String normalized = val.replaceAll("[\\s-]", "").replaceFirst("^(\\+91|0)", "");
                if (!PHONE_PATTERN.matcher(normalized).matches()) {
                    errors.add(err(rowNum, col, val, "IMPORT_MOBILE",
                            "Enter a 10-digit Indian mobile starting with 6, 7, 8 or 9."));
                } else {
                    effective.put(col.key(), normalized);
                }
            }
            case EMAIL -> {
                String lower = val.toLowerCase(Locale.ROOT);
                effective.put(col.key(), lower);
                if (lower.length() > 254 || !EMAIL_PATTERN.matcher(lower).matches()) {
                    errors.add(err(rowNum, col, val, "IMPORT_EMAIL", "Enter a valid email address."));
                }
            }
            case HSN -> {
                if (!HSN_PATTERN.matcher(val).matches()) {
                    errors.add(err(rowNum, col, val, "CATALOG_HSN_INVALID", "HSN must be 4, 6 or 8 digits."));
                }
            }
            case FSSAI -> {
                if (!FSSAI_PATTERN.matcher(val).matches()) {
                    errors.add(err(rowNum, col, val, "PARTY_FSSAI_INVALID", "FSSAI licence must be 14 digits."));
                }
            }
            case UDYAM -> {
                String up = val.toUpperCase(Locale.ROOT);
                effective.put(col.key(), up);
                if (!UDYAM_PATTERN.matcher(up).matches()) {
                    errors.add(err(rowNum, col, val, "PARTY_UDYAM_INVALID",
                            "Use format UDYAM-XX-00-0000000."));
                }
            }
            case IFSC -> {
                String up = val.toUpperCase(Locale.ROOT);
                effective.put(col.key(), up);
                if (!IFSC_PATTERN.matcher(up).matches()) {
                    errors.add(err(rowNum, col, val, "PARTY_IFSC_INVALID",
                            "Enter an 11-character IFSC (e.g. SBIN0001234)."));
                }
            }
        }
    }

    private static void checkRange(int rowNum, ColumnSpec col, String raw, BigDecimal value, List<RowError> errors) {
        if (col.minNumber() != null && value.compareTo(col.minNumber()) < 0) {
            errors.add(err(rowNum, col, raw, "IMPORT_MIN_VALUE",
                    col.label() + " must be at least " + col.minNumber().stripTrailingZeros().toPlainString() + "."));
        } else if (col.maxNumber() != null && value.compareTo(col.maxNumber()) > 0) {
            errors.add(err(rowNum, col, raw, "IMPORT_MAX_VALUE",
                    col.label() + " must be at most " + col.maxNumber().stripTrailingZeros().toPlainString() + "."));
        }
    }

    private static void validateCrossFieldRules(int rowNum, TemplateSpec spec, Map<String, String> v,
            List<RowError> errors, DuplicateTracker dupes) {
        Map<String, ColumnSpec> cols = new HashMap<>();
        for (ColumnSpec c : spec.columns()) {
            cols.put(c.key(), c);
        }

        switch (spec.code()) {
            case "ITEMS" -> {
                dupes.check(rowNum, cols.get("productName"), v.get("productName"), "CATALOG_DUPLICATE_ITEM",
                        "Duplicate Product Name in this file.", errors);
                dupes.check(rowNum, cols.get("productCode"), v.get("productCode"), "CATALOG_DUPLICATE_CODE",
                        "Duplicate Product Code in this file.", errors);
                dupes.check(rowNum, cols.get("barcode"), v.get("barcode"), "CATALOG_DUPLICATE_BARCODE",
                        "Duplicate Barcode in this file.", errors);

                if ("PHARMA".equals(v.get("department"))) {
                    if (v.getOrDefault("manufacturer", "").isBlank()) {
                        errors.add(err(rowNum, cols.get("manufacturer"), "", "CATALOG_MANUFACTURER_REQUIRED",
                                "Manufacturer is required for PHARMA items."));
                    }
                    if (v.getOrDefault("saltComposition", "").isBlank()) {
                        errors.add(err(rowNum, cols.get("saltComposition"), "", "CATALOG_SALT_REQUIRED",
                                "Salt & Strength is required for PHARMA items."));
                    }
                    if (!"YES".equals(v.get("batchEnabled"))) {
                        errors.add(err(rowNum, cols.get("batchEnabled"), v.get("batchEnabled"),
                                "CATALOG_BATCH_REQUIRED", "Pharma items must have Batch Tracked = YES."));
                    }
                    if (!"YES".equals(v.get("expiryTracked"))) {
                        errors.add(err(rowNum, cols.get("expiryTracked"), v.get("expiryTracked"),
                                "CATALOG_EXPIRY_REQUIRED", "Pharma items must have Expiry Tracked = YES."));
                    }
                }
                BigDecimal mrp = parseDecimalOrNull(v.get("defaultMrp"));
                BigDecimal sales = parseDecimalOrNull(v.get("salesPrice"));
                BigDecimal ptr = parseDecimalOrNull(v.get("purchaseRate"));
                if (mrp != null && sales != null && sales.compareTo(mrp) > 0) {
                    errors.add(err(rowNum, cols.get("salesPrice"), v.get("salesPrice"), "PRICING_ABOVE_MRP",
                            "Sales Price cannot exceed Default MRP."));
                }
                if (mrp != null && ptr != null && ptr.compareTo(mrp) > 0) {
                    errors.add(err(rowNum, cols.get("purchaseRate"), v.get("purchaseRate"), "PRICING_ABOVE_MRP",
                            "Purchase Rate cannot exceed Default MRP."));
                }
            }
            case "SUPPLIERS" -> {
                dupes.check(rowNum, cols.get("vendorName"), v.get("vendorName"), "PARTY_DUPLICATE",
                        "Duplicate Vendor Name in this file.", errors);
                dupes.check(rowNum, cols.get("vendorCode"), v.get("vendorCode"), "PARTY_DUPLICATE_CODE",
                        "Duplicate Vendor Code in this file.", errors);
                dupes.check(rowNum, cols.get("gstin"), v.get("gstin"), "PARTY_DUPLICATE_GSTIN",
                        "Duplicate GSTIN in this file.", errors);

                validatePartyGstAndLicences(rowNum, cols, v, false, errors);

                String msme = v.getOrDefault("msmeCategory", "");
                if (("MICRO".equals(msme) || "SMALL".equals(msme) || "MEDIUM".equals(msme))
                        && v.getOrDefault("udyamNo", "").isBlank()) {
                    errors.add(err(rowNum, cols.get("udyamNo"), "", "PARTY_UDYAM_REQUIRED",
                            "Udyam No. is required when MSME Category is Micro, Small, or Medium."));
                }
            }
            case "CUSTOMERS" -> {
                dupes.check(rowNum, cols.get("customerName"), v.get("customerName"), "PARTY_DUPLICATE",
                        "Duplicate Customer Name in this file.", errors);
                dupes.check(rowNum, cols.get("gstin"), v.get("gstin"), "PARTY_DUPLICATE_GSTIN",
                        "Duplicate GSTIN in this file.", errors);

                boolean dlRequired = "RETAILER".equals(v.get("customerType"));
                validatePartyGstAndLicences(rowNum, cols, v, dlRequired, errors);
            }
            case "OPENING_STOCK" -> {
                String combo = v.getOrDefault("itemCodeOrName", "") + "::" + v.getOrDefault("batchNo", "");
                if (!v.getOrDefault("itemCodeOrName", "").isBlank() && !v.getOrDefault("batchNo", "").isBlank()) {
                    dupes.check(rowNum, cols.get("batchNo"), combo, "INVENTORY_DUPLICATE_BATCH",
                            "Duplicate Product + Batch No. in this file.", errors);
                }
                LocalDate mfg = parseDateOrNull(v.get("mfgDate"));
                LocalDate exp = parseDateOrNull(v.get("expiryDate"));
                if (mfg != null && exp != null && !exp.isAfter(mfg)) {
                    errors.add(err(rowNum, cols.get("expiryDate"), v.get("expiryDate"), "INVENTORY_EXPIRY_BEFORE_MFG",
                            "Expiry Date must be after Mfg Date."));
                }
                BigDecimal mrp = parseDecimalOrNull(v.get("mrp"));
                BigDecimal ptr = parseDecimalOrNull(v.get("purchaseRate"));
                BigDecimal sales = parseDecimalOrNull(v.get("salesRate"));
                if (mrp != null && ptr != null && ptr.compareTo(mrp) > 0) {
                    errors.add(err(rowNum, cols.get("purchaseRate"), v.get("purchaseRate"), "PRICING_ABOVE_MRP",
                            "Purchase Rate cannot exceed MRP."));
                }
                if (mrp != null && sales != null && sales.compareTo(mrp) > 0) {
                    errors.add(err(rowNum, cols.get("salesRate"), v.get("salesRate"), "PRICING_ABOVE_MRP",
                            "Sales Rate cannot exceed MRP."));
                }
            }
            default -> {
            }
        }
    }

    private static void validatePartyGstAndLicences(int rowNum, Map<String, ColumnSpec> cols, Map<String, String> v,
            boolean dlRequired, List<RowError> errors) {
        String gstType = v.getOrDefault("gstRegistrationType", "");
        String gstin = v.getOrDefault("gstin", "");
        String pan = v.getOrDefault("pan", "");
        String stateCode = v.getOrDefault("stateCode", "");

        if (("REGULAR".equals(gstType) || "COMPOSITION".equals(gstType)) && gstin.isBlank()) {
            errors.add(err(rowNum, cols.get("gstin"), "", "PARTY_GSTIN_REQUIRED",
                    "GSTIN is required for Regular or Composition registration."));
        }
        if (!gstin.isBlank() && Gstin.hasValidFormat(gstin)) {
            if (!stateCode.isBlank() && !Gstin.stateCode(gstin).equals(stateCode)) {
                errors.add(err(rowNum, cols.get("stateCode"), stateCode, "PARTY_GSTIN_STATE_MISMATCH",
                        "State Code (" + stateCode + ") does not match GSTIN state (" + Gstin.stateCode(gstin) + ")."));
            }
            if (!pan.isBlank() && !Gstin.pan(gstin).equals(pan)) {
                errors.add(err(rowNum, cols.get("pan"), pan, "PARTY_PAN_MISMATCH",
                        "PAN must match characters 3-12 of the GSTIN."));
            }
        }

        String dlNo = v.getOrDefault("drugLicenceNo", "");
        String dlExp = v.getOrDefault("drugLicenceExpiry", "");
        if (dlRequired && dlNo.isBlank()) {
            errors.add(err(rowNum, cols.get("drugLicenceNo"), "", "PARTY_DL_REQUIRED",
                    "Drug Licence No. is required for Retailer customers."));
        }
        if (!dlNo.isBlank()) {
            if (dlNo.length() < 3 || dlNo.length() > 40) {
                errors.add(err(rowNum, cols.get("drugLicenceNo"), dlNo, "PARTY_DL_INVALID",
                        "Drug Licence No. must be 3-40 characters."));
            }
            if (dlExp.isBlank()) {
                errors.add(err(rowNum, cols.get("drugLicenceExpiry"), "", "PARTY_DL_EXPIRY_REQUIRED",
                        "DL Expiry is required when Drug Licence No. is provided."));
            }
        }
    }

    private static boolean containsControlChars(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isISOControl(ch) && ch != '\t') {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal parseDecimalOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate parseDateOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value, STRICT_ISO_DATE);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static RowError err(int rowNumber, ColumnSpec col, String value, String code, String message) {
        return new RowError(rowNumber, col.key(), col.label(), value == null ? "" : value, code, message);
    }

    private static int columnWidth(ColumnSpec col) {
        int base = Math.max(col.headerText().length(), col.hint().length());
        return Math.min(36, Math.max(16, base + 4)) * 256;
    }

    private static String clamp(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    private static CellStyle createHeaderStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.BLACK.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBottomBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
        return style;
    }

    private static CellStyle createHintStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setItalic(true);
        font.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        style.setFont(font);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        return style;
    }

    private static CellStyle createInputStyle(Workbook wb, DataFormat fmt, String format) {
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(fmt.getFormat(format));
        return style;
    }

    private static CellStyle createErrorStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setColor(IndexedColors.DARK_RED.getIndex());
        style.setFont(font);
        style.setWrapText(true);
        return style;
    }

    private static final class DuplicateTracker {
        private final Map<String, Set<String>> seen = new HashMap<>();

        void check(int rowNum, ColumnSpec col, String value, String code, String message, List<RowError> errors) {
            if (col == null || value == null || value.isBlank()) {
                return;
            }
            Set<String> keys = seen.computeIfAbsent(col.key(), k -> new java.util.HashSet<>());
            String norm = value.trim().toUpperCase(Locale.ROOT);
            if (!keys.add(norm)) {
                errors.add(err(rowNum, col, value, code, message));
            }
        }
    }
}
