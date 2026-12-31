package com.setupsworks.marunthagam.modules.audit.service;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.ChainedRow;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Audit log export as CSV or JSON (ADM-18): the same entries and filters as the report, oldest first, with the chain
 * number and hash of each so the file can be checked against the log later. Needs {@code audit.log.export}; the
 * download itself is an audit entry ("every write, sign-in and export"). At most {@code meno.audit.export.max-rows}
 * entries per file; a narrower period gets the rest. Values are already masked in the log.
 */
@Service
public class AuditExportService {

    public static final String EXPORT = "audit.log.export";
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };

    public enum Format {
        CSV("text/csv", "csv"), JSON("application/json", "json");

        final String contentType;
        final String extension;

        Format(String contentType, String extension) {
            this.contentType = contentType;
            this.extension = extension;
        }
    }

    public record Query(UUID userId, AuditAction action, AuditEntity entityType, String entityId, Instant from,
            Instant to) {
    }

    /** {@code total} is how many entries match; {@code truncated} when the file holds fewer than that. */
    public record AuditExportFile(byte[] body, String contentType, String filename, long total, long included,
            boolean truncated) {
    }

    private final AuditChainStore chain;
    private final ObjectProvider<AuditPeople> people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final int maxRows;

    AuditExportService(AuditChainStore chain, ObjectProvider<AuditPeople> people, PermissionChecker permissions,
            AuditRecorder audit, JsonMapper json, @Value("${meno.audit.export.max-rows:50000}") int maxRows) {
        this.chain = chain;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.maxRows = maxRows;
    }

    @Transactional
    public AuditExportFile export(Format format, Query q) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        if (q.from() != null && q.to() != null && !q.from().isBefore(q.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "AUDIT_RANGE_INVALID",
                    "The start of the period must be before its end.");
        }
        AuditLogStore.Filter filter = new AuditLogStore.Filter(tenantId, q.userId(),
                q.action() == null ? null : q.action().name(), q.entityType() == null ? null : q.entityType().name(),
                q.entityId(), q.from(), q.to());
        long total = chain.exportCount(filter);
        Map<UUID, String> names = people.getIfAvailable() == null ? Map.of() : people.getIfAvailable().names(tenantId);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        long[] included = {0};
        boolean truncated = total > maxRows;
        try (Writer out = new OutputStreamWriter(bytes, StandardCharsets.UTF_8)) {
            if (format == Format.CSV) {
                out.write("﻿");
                writeCsvLine(out, "Number", "When (UTC)", "Person", "Action", "Kind of record", "Record", "Summary",
                        "Before", "After", "IP address", "Hash");
            } else {
                out.write("{\"truncated\":" + truncated + ",\"total\":" + total + ",\"entries\":[");
            }
            chain.export(filter, maxRows, row -> {
                try {
                    if (format == Format.CSV) {
                        writeCsvLine(out, row.seq() == 0 ? "" : Long.toString(row.seq()), row.at().toString(),
                                name(names, row), row.action(), row.entityType(), row.entityId(), row.summary(),
                                row.before(), row.after(), row.ip(), row.hash() == null ? "" : AuditKeys.hex(row.hash()));
                    } else {
                        out.write((included[0] == 0 ? "" : ",") + json.writeValueAsString(jsonEntry(row, names)));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                included[0]++;
            });
            if (format == Format.JSON) {
                out.write("]}");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.AUDIT_LOG, null,
                "Downloaded the audit log as " + format.name() + " (" + included[0] + " entries)")
                .after(Map.of("format", format.name(), "entries", included[0], "truncated", truncated)));
        return new AuditExportFile(bytes.toByteArray(), format.contentType + "; charset=utf-8",
                "audit-log." + format.extension, total, included[0], truncated);
    }

    private static String name(Map<UUID, String> names, ChainedRow row) {
        return row.userId() == null ? "" : names.getOrDefault(row.userId(), "");
    }

    private Map<String, Object> jsonEntry(ChainedRow row, Map<UUID, String> names) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("number", row.seq() == 0 ? null : row.seq());
        m.put("id", row.id());
        m.put("at", row.at().toString());
        m.put("userId", row.userId());
        m.put("userName", row.userId() == null ? null : names.get(row.userId()));
        m.put("action", row.action());
        m.put("entityType", row.entityType());
        m.put("entityId", row.entityId());
        m.put("summary", row.summary());
        m.put("before", row.before() == null ? null : json.readValue(row.before(), MAP));
        m.put("after", row.after() == null ? null : json.readValue(row.after(), MAP));
        m.put("ip", row.ip());
        m.put("prevHash", row.prevHash() == null ? null : AuditKeys.hex(row.prevHash()));
        m.put("hash", row.hash() == null ? null : AuditKeys.hex(row.hash()));
        return m;
    }

    private static void writeCsvLine(Writer out, String... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            out.write(i == 0 ? "" : ",");
            out.write(csv(cells[i]));
        }
        out.write("\r\n");
    }

    /** RFC 4180 quoting, and a leading apostrophe on anything a spreadsheet would run as a formula. */
    public static String csv(String cell) {
        if (cell == null) {
            return "";
        }
        String s = cell;
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
