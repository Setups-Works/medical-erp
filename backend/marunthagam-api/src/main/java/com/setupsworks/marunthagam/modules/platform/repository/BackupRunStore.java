package com.setupsworks.marunthagam.modules.platform.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The newest database backup runs (PLT-40). {@code backup_run} is platform data: a backup is of the whole database, so
 * it has no tenant and every business may read it (and nothing here writes; the backup script does). Only
 * {@code status}, the finish time and the upload flag leave this class: no file name, size or path.
 */
@Repository
public class BackupRunStore {

    public record Run(String status, Instant finishedAt, boolean uploaded, String message) {
    }

    private final JdbcTemplate jdbc;

    BackupRunStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Newest first. */
    public List<Run> latest(int limit) {
        return jdbc.query("select status, finished_at, uploaded, message from backup_run order by finished_at desc, id limit ?",
                (rs, n) -> new Run(rs.getString("status"), rs.getTimestamp("finished_at").toInstant(),
                        rs.getBoolean("uploaded"), rs.getString("message")),
                limit);
    }

    /** The newest run that succeeded, or null. */
    public Run latestSucceeded() {
        return jdbc.query("select status, finished_at, uploaded, message from backup_run where status = 'SUCCEEDED' "
                + "order by finished_at desc limit 1",
                (rs, n) -> new Run(rs.getString("status"), rs.getTimestamp("finished_at").toInstant(),
                        rs.getBoolean("uploaded"), rs.getString("message"))).stream().findFirst().orElse(null);
    }
}
