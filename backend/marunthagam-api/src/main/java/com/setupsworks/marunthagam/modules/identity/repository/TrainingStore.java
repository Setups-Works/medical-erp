package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Staff training (ADM-13): Marunthagam's lessons, and each person's attempts and certificates (tenant rows, RLS). */
@Repository
public class TrainingStore {

    private final JdbcTemplate jdbc;

    TrainingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Question(int no, String question, List<String> options, int answer, String explanation) {
    }

    public record Lesson(String code, String title, String summary, int minutes, String permission, String route,
            List<String> steps, int version, List<Question> questions) {

        public String key() {
            return code + ":" + version;
        }
    }

    /** What one person did with one lesson. {@code passedVersion} is the newest version they passed, null for none. */
    public record Result(UUID userId, String lessonCode, Integer passedVersion, int attempts, Instant lastAt) {
    }

    public record Certificate(UUID id, UUID userId, String number, String personName, String businessName,
            List<String> lessons, List<String> lessonKeys, Instant issuedAt) {
    }

    public List<Lesson> lessons() {
        Map<String, List<Question>> questions = new LinkedHashMap<>();
        jdbc.query("""
                select lesson_code, question_no, question, options, answer, explanation from training_question
                 order by lesson_code, question_no""",
                rs -> {
                    questions.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new Question(rs.getInt(2),
                            rs.getString(3), strings(rs, 4), rs.getInt(5), rs.getString(6)));
                });
        return jdbc.query("""
                select code, title, summary, minutes, permission_code, route, steps, version from training_lesson
                 where active order by sort_order""",
                (rs, n) -> new Lesson(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5),
                        rs.getString(6), strings(rs, 7), rs.getInt(8),
                        List.copyOf(questions.getOrDefault(rs.getString(1), List.of()))));
    }

    public List<Result> results(UUID tenantId, List<UUID> userIds) {
        return jdbc.query(con -> {
            var ps = con.prepareStatement("""
                    select user_id, lesson_code, max(lesson_version) filter (where passed), count(*), max(created_at)
                      from training_attempt where tenant_id = ? and user_id = any (?) group by user_id, lesson_code""");
            ps.setObject(1, tenantId);
            ps.setArray(2, con.createArrayOf("uuid", userIds.toArray()));
            return ps;
        }, (rs, n) -> new Result(rs.getObject(1, UUID.class), rs.getString(2), (Integer) rs.getObject(3),
                rs.getInt(4), rs.getTimestamp(5).toInstant()));
    }

    public void addAttempt(UUID tenantId, UUID id, UUID userId, Lesson lesson, List<Integer> answers, int score,
            boolean passed, Instant now) {
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    insert into training_attempt (id, tenant_id, user_id, lesson_code, lesson_version, answers, score,
                        total, passed, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""");
            ps.setObject(1, id);
            ps.setObject(2, tenantId);
            ps.setObject(3, userId);
            ps.setString(4, lesson.code());
            ps.setInt(5, lesson.version());
            ps.setArray(6, con.createArrayOf("integer", answers.toArray()));
            ps.setInt(7, score);
            ps.setInt(8, answers.size());
            ps.setBoolean(9, passed);
            ps.setTimestamp(10, Timestamp.from(now));
            return ps;
        });
    }

    /** Newest certificate of each person. */
    public Map<UUID, Certificate> latestCertificates(UUID tenantId, List<UUID> userIds) {
        Map<UUID, Certificate> out = new LinkedHashMap<>();
        jdbc.query(con -> {
            var ps = con.prepareStatement("""
                    select distinct on (user_id) id, user_id, certificate_no, person_name, business_name, lessons,
                           lesson_keys, issued_at
                      from training_certificate where tenant_id = ? and user_id = any (?)
                     order by user_id, issued_at desc, id desc""");
            ps.setObject(1, tenantId);
            ps.setArray(2, con.createArrayOf("uuid", userIds.toArray()));
            return ps;
        }, rs -> {
            Certificate c = new Certificate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                    rs.getString(4), rs.getString(5), strings(rs, 6), strings(rs, 7), rs.getTimestamp(8).toInstant());
            out.put(c.userId(), c);
        });
        return out;
    }

    public Optional<Certificate> latestCertificate(UUID tenantId, UUID userId) {
        return Optional.ofNullable(latestCertificates(tenantId, List.of(userId)).get(userId));
    }

    /** One certificate at a time per business, so numbers run without a gap and a double click makes only one. */
    public void lockCertificates(UUID tenantId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
        }, "training_certificate:" + tenantId);
    }

    public int certificates(UUID tenantId) {
        Integer n = jdbc.queryForObject("select count(*) from training_certificate where tenant_id = ?", Integer.class,
                tenantId);
        return n == null ? 0 : n;
    }

    public void addCertificate(UUID tenantId, Certificate c) {
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    insert into training_certificate (id, tenant_id, user_id, certificate_no, person_name,
                        business_name, lessons, lesson_keys, issued_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?)""");
            ps.setObject(1, c.id());
            ps.setObject(2, tenantId);
            ps.setObject(3, c.userId());
            ps.setString(4, c.number());
            ps.setString(5, c.personName());
            ps.setString(6, c.businessName());
            ps.setArray(7, con.createArrayOf("text", c.lessons().toArray()));
            ps.setArray(8, con.createArrayOf("text", c.lessonKeys().toArray()));
            ps.setTimestamp(9, Timestamp.from(c.issuedAt()));
            return ps;
        });
    }

    private static List<String> strings(ResultSet rs, int column) throws SQLException {
        return Arrays.asList((String[]) rs.getArray(column).getArray());
    }
}
