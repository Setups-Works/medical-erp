package com.setupsworks.marunthagam.modules.catalog.service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.MedicineCsv;
import com.setupsworks.marunthagam.modules.catalog.domain.MedicineFile;
import com.setupsworks.marunthagam.modules.catalog.domain.MedicineXlsx;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The Medicine export (/masters/items/export, CAT-18): the medicines the Medicine list would show for the same
 * filters, as a CSV or Excel file with the same columns as the Medicine import ({@link ItemImportHandler#columns()} is the one
 * place the column set is defined, so a file downloaded here can be fixed and imported again).
 *
 * <p>Builder's choices, Prakalya to confirm: the header row uses the import's column labels (the import also accepts
 * them); every column is a medicine field, so there is no "active" column (the import has none: the status filter
 * decides what is in the file, and an import always creates active medicines); a file holds at most
 * {@link ItemExportProperties#maxRows()} medicines.
 *
 * <p>The file is written while the rows are read, {@code batchSize} at a time, in the request's own thread (so the
 * tenant stays set). The count, the size check and the audit entry are one short transaction that ends before the
 * first byte is sent, so a slow download never holds a database transaction open, and the entry survives a download
 * the person cancels. The controller checks {@code catalog.item.export}; the export centre comes in through {@code ItemExports}.
 */
@Service
public class ItemExportService implements com.setupsworks.marunthagam.modules.catalog.api.ItemExports {

    private static final String EXPORT = "catalog.item.export";

    /** The file to write. Both hold the same columns, and the import reads both. */
    public enum Format {
        CSV("csv", "text/csv;charset=UTF-8"),
        XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

        private final String extension;
        private final String contentType;

        Format(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        MedicineFile open(OutputStream out, List<String> header) throws IOException {
            return this == XLSX ? new MedicineXlsx(out, header) : new MedicineCsv(out, header);
        }
    }

    /** The date in the file name is the pharmacy's local day; India only for now (no tenant time zone setting yet). */
    private static final ZoneId LOCAL_DAY = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** The list's filters (the same query-string values as {@code GET /api/v1/items}). */
    public record Request(String q, UUID manufacturerId, String dosageForm, String schedule, ItemStatusFilter status) {
    }

    /** Where the file goes. Called once, after every check has passed, so the caller can set its headers then. */
    @FunctionalInterface
    public interface Sink {
        OutputStream open(String filename, String contentType) throws IOException;
    }

    private final ItemRepository items;
    private final ItemListService list;
    private final ItemImportHandler columns;
    private final ItemExportProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final TransactionTemplate reading;

    ItemExportService(ItemRepository items, ItemListService list, ItemImportHandler columns,
            ItemExportProperties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.items = items;
        this.list = list;
        this.columns = columns;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.reading = new TransactionTemplate(transactionManager);
        this.reading.setReadOnly(true);
    }

    /** For the export centre, which has no controller of this module in front of it. */
    @Override
    public long export(String q, com.setupsworks.marunthagam.common.export.ReportExporter.Sink sink) {
        permissions.require(EXPORT);
        return export(new Request(q, null, null, null, ItemStatusFilter.ALL), Format.CSV, sink::open);
    }

    /** Writes the file to the sink and returns how many medicines it holds. */
    public long export(Request request, Format format, Sink sink) {
        ItemFilter filter = list.filter(request.q(), request.manufacturerId(),
                request.dosageForm(), request.schedule(), request.status());

        long total = tx.execute(status -> {
            long n = items.count(ItemSpecifications.byName(filter));
            if (n > properties.maxRows()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_EXPORT_TOO_LARGE",
                        "That is more than " + properties.maxRows() + " medicines (" + n
                                + "). Narrow the filters (manufacturer, dosage form, schedule or search) and try again.");
            }
            // Reads aren't audited, but this hands the whole master out of the system: say who took it and with what.
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.ITEM, null,
                    "Downloaded the medicine list (" + n + " medicines)").after(auditedFilters(request, format, n)));
            return n;
        });

        List<ImportColumn> cols = columns.columns();
        String filename = "medicines-" + STAMP.format(clock.instant().atZone(LOCAL_DAY)) + "." + format.extension;
        try (OutputStream out = sink.open(filename, format.contentType);
                MedicineFile file = format.open(out, cols.stream().map(ImportColumn::label).toList())) {
            int offset = 0;
            long written = 0;
            while (written < total) {
                // A limit past the count taken above stops the file growing if rows are added while it is written.
                int size = (int) Math.min(properties.batchSize(), total - written);
                int from = offset;
                List<Item> rows = reading.execute(status -> items.findRange(ItemSpecifications.byName(filter), from, size));
                if (rows.isEmpty()) {
                    break;
                }
                for (Item row : rows) {
                    file.row(cells(cols, row));
                }
                offset += rows.size();
                written += rows.size();
            }
            file.finish();
            return written;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, Object> auditedFilters(Request r, Format format, long rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rows", rows);
        m.put("format", format.name());
        putIfSet(m, "search", r.q());
        putIfSet(m, "manufacturerId", r.manufacturerId());
        putIfSet(m, "dosageForm", r.dosageForm());
        putIfSet(m, "schedule", r.schedule());
        m.put("status", r.status().name());
        return m;
    }

    private static void putIfSet(Map<String, Object> m, String key, Object value) {
        if (value != null && !value.toString().isBlank()) {
            m.put(key, value);
        }
    }

    /** One value per import column, by the column's key, in the column order. */
    private static List<String> cells(List<ImportColumn> cols, Item r) {
        List<String> cells = new ArrayList<>(cols.size());
        for (ImportColumn c : cols) {
            cells.add(switch (c.key()) {
                case "name" -> r.getName();
                case "code" -> r.getCode();
                case "printName" -> r.getPrintName();
                case "brand" -> r.getBrand();
                case "genericName" -> r.getGenericName();
                case "composition" -> r.getComposition();
                case "manufacturerName" -> r.getManufacturer() == null ? null : r.getManufacturer().getName();
                case "dosageForm" -> r.getDosageForm();
                case "packType" -> r.getPackType();
                case "packQuantity" -> r.getPackQuantity() == null ? null
                        : r.getPackQuantity().stripTrailingZeros().toPlainString();
                case "packLabel" -> r.getPackLabel();
                case "schedule" -> r.getSchedule();
                case "rxRequired" -> r.getRxRequired() == null ? null : r.getRxRequired() ? "Yes" : "No";
                case "hsnCode" -> r.getHsnCode();
                // A column added to the import must be added here too: fail loudly, never write a wrong file.
                default -> throw new IllegalStateException("The medicine export has no value for column " + c.key());
            });
        }
        return cells;
    }
}
