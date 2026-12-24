package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.media.Schema;

/** When Marunthagam's backups last ran (ADM-08). Read only; failure messages stay with Marunthagam staff. */
@Service
public class BackupStatusService {

    @Schema(name = "BackupRunSummary")
    public record Run(Instant finishedAt, boolean succeeded, boolean copiedOffsite) {
    }

    /** {@code lastSuccessAt} is null when no successful run has been reported. */
    @Schema(name = "BackupStatus")
    public record Status(Instant lastSuccessAt, List<Run> recent) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;

    BackupStatusService(JdbcTemplate jdbc, PermissionChecker permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public Status status() {
        permissions.require("data.exit.manage");
        List<Run> recent = jdbc.query(
                "select finished_at, status, uploaded from backup_run order by finished_at desc limit 14",
                (rs, i) -> new Run(rs.getTimestamp("finished_at").toInstant(), "SUCCEEDED".equals(rs.getString("status")),
                        rs.getBoolean("uploaded")));
        Instant last = jdbc.query(
                "select finished_at from backup_run where status = 'SUCCEEDED' order by finished_at desc limit 1",
                (rs, i) -> rs.getTimestamp(1).toInstant()).stream().findFirst().orElse(null);
        return new Status(last, recent);
    }
}
