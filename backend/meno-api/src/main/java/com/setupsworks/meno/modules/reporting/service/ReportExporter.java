package com.setupsworks.meno.modules.reporting.service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.reporting.domain.ReportCsv;
import com.setupsworks.meno.security.PermissionChecker;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The one export engine every report uses (RPT-16): permission, row cap, audit entry, then the CSV written while the
 * rows are read, {@code batchSize} at a time, in the request's own thread (the tenant is a thread-local).
 *
 * <p>The count, the size check and the audit entry are one short transaction that ends before the first byte is
 * sent, so a slow download never holds a database transaction open and the entry survives a cancelled download. Each
 * batch is its own short read-only transaction. A report only describes itself with an {@link Export}.
 */
@Service
public class ReportExporter {

    public static final String CONTENT_TYPE = "text/csv;charset=UTF-8";
    /** The date in the file name is the pharmacy's local day; India only for now (no tenant time zone setting yet). */
    private static final ZoneId LOCAL_DAY = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** Reads one batch of the report: already formatted cells, in header order. */
    @FunctionalInterface
    public interface BatchReader {
        List<List<String>> read(int offset, int limit);
    }

    /**
     * What a report hands over. {@code fileBase} is the file name without date and extension; {@code label} is the
     * sentence in the audit entry ("purchase invoices"); {@code filters} are the (non secret) filters used.
     */
    public record Export(String permission, String fileBase, String label, List<String> header,
            LongSupplier count, BatchReader reader, Map<String, Object> filters) {
    }

    /** Where the file goes. Called once, after every check has passed, so the caller can set its headers then. */
    @FunctionalInterface
    public interface Sink {
        OutputStream open(String filename, String contentType) throws IOException;
    }

    private final ReportExportProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final TransactionTemplate writeTx;

    ReportExporter(ReportExportProperties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setReadOnly(true);
        this.writeTx = new TransactionTemplate(transactionManager);
    }

    /** Writes the file to the sink and returns how many data rows it holds. */
    public long export(Export export, Sink sink) {
        permissions.require(export.permission());

        long total = tx.execute(status -> {
            long n = export.count().getAsLong();
            if (n > properties.maxRows()) {
                throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORTING_EXPORT_TOO_LARGE",
                        "That is more than " + properties.maxRows() + " rows (" + n
                                + "). Narrow the filters (dates, supplier or branch) and try again.");
            }
            return n;
        });
        // Reads aren't audited, but an export hands the data out of the system: say who took what, and with which
        // filters. Its own (writing) transaction, so the read-only template above is not used for it.
        recordAudit(export, total);

        String filename = export.fileBase() + "-" + STAMP.format(clock.instant().atZone(LOCAL_DAY)) + ".csv";
        try (OutputStream out = sink.open(filename, CONTENT_TYPE); ReportCsv csv = new ReportCsv(out, export.header())) {
            int offset = 0;
            long written = 0;
            while (written < total) {
                // A limit past the count taken above stops the file growing if rows are added while it is written.
                int size = (int) Math.min(properties.batchSize(), total - written);
                int from = offset;
                List<List<String>> rows = tx.execute(status -> export.reader().read(from, size));
                if (rows == null || rows.isEmpty()) {
                    break;
                }
                for (List<String> row : rows) {
                    csv.row(row);
                }
                offset += rows.size();
                written += rows.size();
            }
            return written;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void recordAudit(Export export, long rows) {
        writeTx.executeWithoutResult(status -> audit.record(
                AuditEvent.of(AuditAction.EXPORT, AuditEntity.REPORT, null,
                        "Downloaded " + export.label() + " (" + rows + " rows)")
                        .after(withRows(export.filters(), rows))));
    }

    private static Map<String, Object> withRows(Map<String, Object> filters, long rows) {
        Map<String, Object> m = new java.util.LinkedHashMap<>(filters);
        m.put("rows", rows);
        return m;
    }
}
