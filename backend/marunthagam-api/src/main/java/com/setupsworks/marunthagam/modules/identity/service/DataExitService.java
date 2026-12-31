package com.setupsworks.marunthagam.modules.identity.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.exit.ErasureTask;
import com.setupsworks.marunthagam.common.export.ExportSource;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.repository.TenantExitStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Data residency and leaving Marunthagam (/admin/data, PLT-37). Residency: where the business's data, backups and files are kept, from the server's configuration, against the list of Indian regions the operator
 * configured. Exit: the owner asks to leave; the full export (a ZIP of every export source, plus a manifest) can be taken any time while the request is open; after the cooling-off period the owner types the
 * business name and the data is erased, every sign-in is closed and a deletion certificate is issued that lists what was erased and what is kept by law, with the rule and how long (retention_rule). Records the
 * law makes a business keep (tax invoices, books of account, restricted-drug sale records) are never deleted by this flow: each module reports them through {@link ErasureTask}.
 */
@Service
@EnableConfigurationProperties(DataExitService.Properties.class)
public class DataExitService {

    @ConfigurationProperties("meno.residency")
    public record Properties(@DefaultValue("") String dataRegion, @DefaultValue("") String backupRegion, @DefaultValue("") String storageRegion, @DefaultValue("") String provider,
            @DefaultValue List<String> indianRegions, @DefaultValue("30") int coolingOffDays, @DefaultValue("536870912") long maxExportBytes) {

        public Properties {
            if (coolingOffDays < 0 || coolingOffDays > 365 || maxExportBytes < 1024) {
                throw new IllegalArgumentException("meno.residency: cooling-off days must be 0 to 365 and the export limit at least 1 KiB");
            }
            indianRegions = indianRegions == null ? List.of() : indianRegions.stream().map(r -> r.trim().toLowerCase(Locale.ROOT)).filter(r -> !r.isEmpty()).toList();
        }
    }

    public static final String VIEW = "data.exit.view";
    public static final String MANAGE = "data.exit.manage";
    private static final int HISTORY = 10;

    @Schema(name = "DataLocation")
    public record Location(String key, String label, String region, String verdict) {
    }

    @Schema(name = "RetentionRule")
    public record RuleView(String code, String label, String legalBasis, int years, String sourceUrl, String confidence) {
    }

    @Schema(name = "ExitErasure")
    public record ErasedView(String code, String label, long records) {
    }

    @Schema(name = "ExitKept")
    public record KeptView(String label, String ruleCode, String ruleLabel, String legalBasis, int years, long records, LocalDate newest, LocalDate keepUntil) {
    }

    @Schema(name = "ExitCertificate")
    public record Certificate(String number, String businessName, Instant issuedAt, Instant requestedAt, Instant exportedAt, List<ErasedView> erased, List<KeptView> kept, int usersClosed, String statement) {
    }

    @Schema(name = "ExitRequest")
    public record ExitView(String id, String status, String reason, Instant requestedAt, String requestedBy, LocalDate eraseAfter, boolean coolingOff, String exportName, Long exportSize, Integer exportFiles,
            Long exportRows, Instant exportedAt, Instant completedAt, String certificateNo, Instant cancelledAt) {
    }

    @Schema(name = "DataResidency")
    public record Status(List<Location> locations, boolean residencyOk, String provider, List<String> indianRegions, List<RuleView> rules, List<String> erases, ExitView exit, List<ExitView> history, String confirmPhrase,
            int coolingOffDays, boolean canManage) {
    }

    @Schema(name = "ExitRequestBody")
    public record StartBody(UUID id, String reason) {
    }

    @Schema(name = "ExitCompleteBody")
    public record CompleteBody(String confirm) {
    }

    public record Download(String fileName, String contentType, byte[] bytes) {
    }

    private static final TypeReference<Certificate> CERT = new TypeReference<>() {
    };

    private final Properties properties;
    private final TenantExitStore store;
    private final List<ExportSource> sources;
    private final List<ErasureTask> tasks;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    DataExitService(Properties properties, TenantExitStore store, List<ExportSource> sources, List<ErasureTask> tasks, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock,
            PlatformTransactionManager txm) {
        this.properties = properties;
        this.store = store;
        this.sources = sources;
        this.tasks = tasks;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.tx = new TransactionTemplate(txm);
    }

    public Status status() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Location> where = List.of(location("database", "Database", properties.dataRegion()), location("backups", "Backups", properties.backupRegion()), location("files", "Files and attachments", properties.storageRegion()));
        boolean ok = where.stream().allMatch(l -> "IN_INDIA".equals(l.verdict()));
        List<TenantExitStore.Exit> history = store.history(tenantId, HISTORY);
        TenantExitStore.Exit current = store.current(tenantId).orElse(null);
        return new Status(where, ok, properties.provider(), properties.indianRegions(), store.rules().stream().map(r -> new RuleView(r.code(), r.label(), r.legalBasis(), r.years(), r.sourceUrl(), r.confidence())).toList(),
                tasks.stream().filter(ErasureTask::erases).map(ErasureTask::label).distinct().sorted().toList(), current == null ? null : view(current), history.stream().map(this::view).toList(),
                permissions.has(MANAGE) ? store.businessName(tenantId) : null, properties.coolingOffDays(), permissions.has(MANAGE));
    }

    private Location location(String key, String label, String region) {
        String r = region == null ? "" : region.trim().toLowerCase(Locale.ROOT);
        String verdict = r.isEmpty() ? "NOT_SET" : properties.indianRegions().contains(r) ? "IN_INDIA" : "OUTSIDE_INDIA";
        return new Location(key, label, r.isEmpty() ? null : r, verdict);
    }

    private ExitView view(TenantExitStore.Exit e) {
        boolean cooling = "REQUESTED".equals(e.status()) && clock.instant().atZone(clock.getZone()).toLocalDate().isBefore(e.eraseAfter());
        return new ExitView(e.id().toString(), e.status(), e.reason(), e.requestedAt(), e.requestedBy(), e.eraseAfter(), cooling, e.exportName(), e.exportSize(), e.exportFiles(), e.exportRows(), e.exportAt(), e.completedAt(), e.certificateNo(),
                e.cancelledAt());
    }

    // ---------------------------------------------------------------- ask to leave

    public ExitView request(StartBody body) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        String reason = body.reason() == null || body.reason().isBlank() ? null : body.reason().trim();
        if (reason != null && reason.length() > 500) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "DATA_EXIT_INVALID", "Keep the reason to 500 characters.").setProperty("field", "reason");
        }
        UUID id = body.id() == null ? UUID.randomUUID() : body.id();
        TenantExitStore.Exit replay = store.find(tenantId, id).orElse(null);
        if (replay != null) {
            return view(replay);
        }
        if (store.current(tenantId).filter(e -> "REQUESTED".equals(e.status())).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_OPEN", "A request to leave is already open. Cancel it or finish it first.");
        }
        if (store.current(tenantId).filter(e -> "COMPLETED".equals(e.status())).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_DONE", "This business has already left. Its data has been erased.");
        }
        Instant now = clock.instant();
        LocalDate after = now.atZone(clock.getZone()).toLocalDate().plusDays(properties.coolingOffDays());
        tx.executeWithoutResult(s -> {
            store.insert(tenantId, id, reason, by, now, after);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TENANT_EXIT, id.toString(), "Asked to leave Marunthagam: data can be erased from " + after));
        });
        return view(store.find(tenantId, id).orElseThrow());
    }

    public ExitView cancel(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Instant now = clock.instant();
        Boolean done = tx.execute(s -> {
            boolean ok = store.cancel(tenantId, id, TenantContext.userId().orElseThrow(), now);
            if (ok) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TENANT_EXIT, id.toString(), "Cancelled the request to leave Marunthagam"));
            }
            return ok;
        });
        if (!Boolean.TRUE.equals(done)) {
            throw open(tenantId, id);
        }
        return view(store.find(tenantId, id).orElseThrow());
    }

    // ---------------------------------------------------------------- full export

    /** Runs every export source the person may see into one ZIP with a manifest; can be taken again while the request is open (the newest copy replaces the old one). */
    public ExitView export(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        TenantExitStore.Exit exit = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NOT_FOUND", "We couldn’t find that request."));
        if (!"REQUESTED".equals(exit.status())) {
            throw open(tenantId, id);
        }
        Zip zip = buildZip();
        byte[] bytes = zip.bytes();
        Instant now = clock.instant();
        String name = "meno-full-export-" + now.atZone(clock.getZone()).toLocalDate() + ".zip";
        int taken = zip.files();
        long takenRows = zip.rows();
        tx.executeWithoutResult(s -> {
            if (!store.saveExport(tenantId, id, bytes, name, taken, takenRows, TenantContext.userId().orElseThrow(), now)) {
                throw open(tenantId, id);
            }
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.TENANT_EXIT, id.toString(), "Took the full export (" + taken + " files, " + takenRows + " rows)"));
        });
        return view(store.find(tenantId, id).orElseThrow());
    }

    private record Zip(byte[] bytes, int files, long rows) {
    }

    /** Every export source the person may see, as one ZIP with a manifest. */
    private Zip buildZip() {
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        StringBuilder manifest = new StringBuilder("file,source,group,rows,status\n");
        long rows = 0;
        int files = 0;
        try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
            for (ExportSource source : sources) {
                String file = source.code() + ".csv";
                ByteArrayOutputStream one = new ByteArrayOutputStream();
                try {
                    long n = source.run(new ExportSource.Params(Map.of()), (name, type) -> one);
                    zip.putNextEntry(new ZipEntry(file));
                    one.writeTo(zip);
                    zip.closeEntry();
                    rows += n;
                    files++;
                    manifest.append(csv(file, source.label(), source.group(), String.valueOf(n), "EXPORTED"));
                } catch (MarunthagamException e) {
                    manifest.append(csv(file, source.label(), source.group(), "0", "SKIPPED: " + e.getMessage()));
                }
                if (zipBytes.size() > properties.maxExportBytes()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_TOO_BIG", "The export is larger than this server allows in one file. Export the biggest reports from the Export centre first.");
                }
            }
            zip.putNextEntry(new ZipEntry("manifest.csv"));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (IOException e) {
            throw new MarunthagamException(HttpStatus.INTERNAL_SERVER_ERROR, "DATA_EXIT_EXPORT_FAILED", "Couldn’t build the export. Try again.");
        }
        return new Zip(zipBytes.toByteArray(), files, rows);
    }

    /** PLT-17 / ADM-07 / ADM-08: the same full copy at any time, without asking to leave. Nothing is stored. */
    public Download fullExport() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Zip zip = buildZip();
        tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.TENANT_EXIT, tenantId.toString(),
                "Downloaded all data (" + zip.files() + " files, " + zip.rows() + " rows)")));
        String name = "meno-full-export-" + clock.instant().atZone(clock.getZone()).toLocalDate() + ".zip";
        return new Download(name, "application/zip", zip.bytes());
    }

    private static String csv(String... cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            b.append(i == 0 ? "" : ",").append('"').append(cells[i].replace("\"", "\"\"")).append('"');
        }
        return b.append('\n').toString();
    }

    public Download downloadExport(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        TenantExitStore.Exit exit = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NOT_FOUND", "We couldn’t find that request."));
        byte[] bytes = store.exportBytes(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_NO_EXPORT", "Take the full export first."));
        tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.TENANT_EXIT, id.toString(), "Downloaded the full export")));
        return new Download(exit.exportName(), "application/zip", bytes);
    }

    // ---------------------------------------------------------------- erase and certificate

    /** Erases the business's data, closes every sign-in and issues the certificate. Needs the full export, the end of the cooling-off period and the business name typed in. */
    public Certificate complete(UUID id, CompleteBody body) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        TenantExitStore.Exit exit = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NOT_FOUND", "We couldn’t find that request."));
        if (!"REQUESTED".equals(exit.status())) {
            if ("COMPLETED".equals(exit.status())) {
                return certificate(id);
            }
            throw open(tenantId, id);
        }
        String name = store.businessName(tenantId);
        if (body == null || body.confirm() == null || !body.confirm().trim().equals(name)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "DATA_EXIT_CONFIRM", "Type the business name exactly to confirm.").setProperty("field", "confirm");
        }
        if (exit.exportAt() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_NO_EXPORT", "Take and download the full export before the data is erased.");
        }
        Instant now = clock.instant();
        LocalDate today = now.atZone(clock.getZone()).toLocalDate();
        if (today.isBefore(exit.eraseAfter())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_COOLING_OFF", "The data can be erased from " + exit.eraseAfter() + ". Until then you can still cancel.");
        }
        List<RuleView> rules = store.rules().stream().map(r -> new RuleView(r.code(), r.label(), r.legalBasis(), r.years(), r.sourceUrl(), r.confidence())).toList();
        Certificate certificate = tx.execute(s -> {
            List<ErasedView> erased = new ArrayList<>();
            List<KeptView> kept = new ArrayList<>();
            for (ErasureTask t : tasks) {
                long n = t.erase(tenantId);
                if (t.erases()) {
                    erased.add(new ErasedView(t.code(), t.label(), n));
                }
                for (ErasureTask.Retained r : t.retained(tenantId)) {
                    RuleView rule = rules.stream().filter(x -> x.code().equals(r.ruleCode())).findFirst()
                            .orElseThrow(() -> new IllegalStateException("No retention rule " + r.ruleCode() + " for " + t.code()));
                    kept.add(new KeptView(r.label(), rule.code(), rule.label(), rule.legalBasis(), rule.years(), r.records(), r.newest(), r.newest() == null ? null : r.newest().plusYears(rule.years())));
                }
            }
            int closed = store.disableUsers(tenantId);
            String number = "EXIT/" + today.getYear() + "/" + tenantId.toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
            Certificate c = new Certificate(number, name, now, exit.requestedAt(), exit.exportAt(), List.copyOf(erased), List.copyOf(kept), closed,
                    "The data listed as erased was deleted from Marunthagam. The records listed as kept are held only because the law requires it, are not used for any other purpose, and are deleted when the period shown ends.");
            if (!store.complete(tenantId, id, number, json.writeValueAsString(c), by, now)) {
                throw open(tenantId, id);
            }
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.TENANT_EXIT, id.toString(), "Erased the business's data and issued deletion certificate " + number));
            return c;
        });
        return certificate;
    }

    public Certificate certificate(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        TenantExitStore.Exit exit = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NOT_FOUND", "We couldn’t find that request."));
        if (exit.certificate() == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NO_CERTIFICATE", "No certificate has been issued for this request.");
        }
        return json.readValue(exit.certificate(), CERT);
    }

    public Download certificatePdf(UUID id) {
        Certificate c = certificate(id);
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            List<String[]> lines = new ArrayList<>();
            lines.add(new String[] { "B", "Data deletion certificate" });
            lines.add(new String[] { "P", "Certificate number: " + c.number() });
            lines.add(new String[] { "P", "Business: " + c.businessName() });
            lines.add(new String[] { "P", "Asked to leave: " + c.requestedAt() + "   Full export taken: " + c.exportedAt() });
            lines.add(new String[] { "P", "Issued: " + c.issuedAt() + "   Sign-ins closed: " + c.usersClosed() });
            lines.add(new String[] { "P", "" });
            lines.add(new String[] { "B", "Erased" });
            c.erased().forEach(e -> lines.add(new String[] { "P", e.label() + ": " + e.records() + " records" }));
            lines.add(new String[] { "P", "" });
            lines.add(new String[] { "B", "Kept because the law requires it" });
            if (c.kept().isEmpty()) {
                lines.add(new String[] { "P", "Nothing is kept." });
            }
            c.kept().forEach(k -> {
                lines.add(new String[] { "P", k.label() + ": " + k.records() + " records, kept until " + k.keepUntil() + " (" + k.years() + " years from the newest record, " + k.newest() + ")" });
                lines.add(new String[] { "P", "   " + k.legalBasis() });
            });
            lines.add(new String[] { "P", "" });
            lines.add(new String[] { "P", c.statement() });
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            float y = PDRectangle.A4.getHeight() - 56;
            for (String[] line : lines) {
                for (String part : wrap(line[1], 95)) {
                    if (y < 56) {
                        cs.close();
                        page = new PDPage(PDRectangle.A4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = PDRectangle.A4.getHeight() - 56;
                    }
                    cs.beginText();
                    cs.setFont("B".equals(line[0]) ? bold : plain, "B".equals(line[0]) ? 13 : 10);
                    cs.newLineAtOffset(48, y);
                    cs.showText(ascii(part));
                    cs.endText();
                    y -= "B".equals(line[0]) ? 20 : 14;
                }
            }
            cs.close();
            doc.save(out);
            return new Download("deletion-certificate-" + c.number().replace('/', '-') + ".pdf", "application/pdf", out.toByteArray());
        } catch (IOException e) {
            throw new MarunthagamException(HttpStatus.INTERNAL_SERVER_ERROR, "DATA_EXIT_PDF_FAILED", "Couldn’t build the certificate. Try again.");
        }
    }

    /** The standard PDF fonts hold Latin-1 only. */
    private static String ascii(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            b.append(ch < 256 ? ch : '?');
        }
        return b.toString();
    }

    private static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        String rest = text == null ? "" : text;
        while (rest.length() > width) {
            int cut = rest.lastIndexOf(' ', width);
            cut = cut <= 0 ? width : cut;
            out.add(rest.substring(0, cut));
            rest = rest.substring(cut).stripLeading();
        }
        out.add(rest);
        return out;
    }

    private MarunthagamException open(UUID tenantId, UUID id) {
        return store.find(tenantId, id).isEmpty() ? new MarunthagamException(HttpStatus.NOT_FOUND, "DATA_EXIT_NOT_FOUND", "We couldn’t find that request.")
                : new MarunthagamException(HttpStatus.CONFLICT, "DATA_EXIT_CLOSED", "That request is no longer open.");
    }
}
