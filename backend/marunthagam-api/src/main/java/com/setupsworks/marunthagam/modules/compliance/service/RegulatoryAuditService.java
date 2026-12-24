package com.setupsworks.marunthagam.modules.compliance.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.audit.api.AuditTrail;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** CMP-11: the compliance activity log and the inspection pack a drug inspector is handed. */
@Service
public class RegulatoryAuditService {

    public static final String VIEW = "compliance.audit.view";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int SCREEN_ROWS = 500;
    private static final int PACK_ROWS = 20_000;
    private static final Set<AuditEntity> TRAIL = Set.of(AuditEntity.LICENCE, AuditEntity.PRESCRIPTION,
            AuditEntity.PRESCRIPTION_ACCESS, AuditEntity.PRESCRIPTION_ATTACHMENT,
            AuditEntity.PRESCRIPTION_VAULT_POLICY, AuditEntity.SCHEDULE_RULE, AuditEntity.BANNED_DRUG,
            AuditEntity.CEILING_PRICE, AuditEntity.PHARMACIST, AuditEntity.DOCTOR, AuditEntity.STOCK_DESTRUCTION);

    @Schema(name = "ComplianceActivity")
    public record Activity(Instant at, String user, String action, String record, String summary) {
    }

    @Schema(name = "ComplianceActivityList")
    public record Listing(List<Activity> items) {
    }

    public record Pack(String filename, byte[] bytes) {
    }

    private final AuditTrail trail;
    private final ScheduleRegisterService registers;
    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RegulatoryAuditService(AuditTrail trail, ScheduleRegisterService registers, JdbcTemplate jdbc,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.trail = trail;
        this.registers = registers;
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Listing activity(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        return new Listing(lines(from, to, SCREEN_ROWS));
    }

    private List<Activity> lines(LocalDate from, LocalDate to, int limit) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 366) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_PERIOD_INVALID",
                    "Choose a period of a year or less.").setProperty("field", "to");
        }
        return trail.between(TRAIL, from.atStartOfDay(INDIA).toInstant(),
                to.plusDays(1).atStartOfDay(INDIA).toInstant(), limit).stream()
                .map(l -> new Activity(l.at(), l.userName(), l.action(), l.entity(), l.summary())).toList();
    }

    /**
     * A ZIP of CSV files. The schedule registers carry patient names, so they go in only for someone who may open the
     * register, and the register logs that access itself.
     */
    @Transactional
    public Pack pack(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Activity> activity = lines(from, to, PACK_ROWS);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            List<List<Object>> rows = new ArrayList<>();
            activity.forEach(a -> rows.add(Arrays.asList(a.at(), a.user(), a.action(), a.record(), a.summary())));
            csv(zip, "activity.csv", List.of("When", "Who", "Action", "Record", "What happened"), rows);
            csv(zip, "drug-licences.csv", List.of("Kind", "Number", "Valid to"), jdbc.query(
                    "select kind, number, valid_to from licence where tenant_id = ? order by kind, number",
                    (rs, i) -> Arrays.<Object>asList(rs.getString(1), rs.getString(2), rs.getObject(3)), tenantId));
            csv(zip, "stock-destruction.csv",
                    List.of("Number", "Destroyed on", "Place", "Agency", "Status", "Notes"),
                    jdbc.query("""
                            select doc_no, destroyed_on, location, agency, status, notes from stock_destruction
                             where tenant_id = ? and destroyed_on between ? and ? order by destroyed_on, doc_no""",
                            (rs, i) -> Arrays.<Object>asList(rs.getString(1), rs.getObject(2), rs.getString(3),
                                    rs.getString(4), rs.getString(5), rs.getString(6)),
                            tenantId, from, to));
            if (permissions.has(ScheduleRegisterService.VIEW)) {
                for (var schedule : registers.options().schedules()) {
                    var file = registers.export(null, schedule.code(), from, to, null, null);
                    entry(zip, file.filename(), file.bytes());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.REPORT, tenantId,
                "Downloaded the inspection pack for " + from + " to " + to));
        return new Pack("inspection-pack-" + LocalDate.now(clock.withZone(INDIA)) + ".zip", out.toByteArray());
    }

    private static void csv(ZipOutputStream zip, String name, List<String> header, List<List<Object>> rows)
            throws IOException {
        StringBuilder text = new StringBuilder(String.join(",", header)).append("\r\n");
        for (List<Object> row : rows) {
            text.append(String.join(",", row.stream().map(RegulatoryAuditService::cell).toList())).append("\r\n");
        }
        entry(zip, name, text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Quoted, and never starting with a character a spreadsheet would run as a formula. */
    private static String cell(Object value) {
        String v = value == null ? "" : value.toString();
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return '"' + v.replace("\"", "\"\"") + '"';
    }

    private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}
