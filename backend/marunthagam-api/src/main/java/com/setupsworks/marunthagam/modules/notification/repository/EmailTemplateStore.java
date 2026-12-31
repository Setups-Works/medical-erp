package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Layout;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Template;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Variable;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Plain JDBC on {@code email_template} and {@code email_layout} (V202612320500): read by all, written by staff (RLS). */
@Repository
public class EmailTemplateStore {

    private static final String SELECT = """
            select code, category, label, description, has_button, variables::text as variables, updated_at, version,
                subject is not null as customised, coalesce(subject, default_subject) as subject,
                coalesce(heading, default_heading) as heading, coalesce(body, default_body) as body,
                coalesce(button_label, default_button) as button_label
            from email_template""";

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;

    EmailTemplateStore(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** As stored: {@code required} is written only when true. */
    private record StoredVariable(String name, String label, String sample, Boolean required) {
    }

    private List<Variable> variables(String stored) {
        return Stream.of(json.readValue(stored, StoredVariable[].class))
                .map(v -> new Variable(v.name(), v.label(), v.sample(), Boolean.TRUE.equals(v.required()))).toList();
    }

    private Template row(ResultSet rs, int n) throws SQLException {
        return new Template(rs.getString("code"), rs.getString("category"), rs.getString("label"),
                rs.getString("description"), rs.getString("subject"), rs.getString("heading"), rs.getString("body"),
                rs.getString("button_label"), rs.getBoolean("has_button"), rs.getBoolean("customised"),
                variables(rs.getString("variables")),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    public List<Template> all() {
        return jdbc.query(SELECT + " order by sort_order", this::row);
    }

    public Optional<Template> find(String code) {
        return jdbc.query(SELECT + " where code = :c", new MapSqlParameterSource("c", code), this::row).stream().findFirst();
    }

    /** {@code draft} null clears the staff's wording. False when {@code version} is no longer the current one. */
    public boolean update(String code, long version, Draft draft, UUID by, Instant now) {
        return jdbc.update("""
                update email_template set subject = :s, heading = :h, body = :b, button_label = :l, updated_at = :now,
                    updated_by = :by, version = version + 1
                where code = :c and version = :v""",
                new MapSqlParameterSource("c", code).addValue("v", version)
                        .addValue("s", draft == null ? null : draft.subject())
                        .addValue("h", draft == null ? null : draft.heading())
                        .addValue("b", draft == null ? null : draft.body())
                        .addValue("l", draft == null ? null : draft.buttonLabel())
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    public Layout layout() {
        return jdbc.queryForObject("select footer_text, support_email, version from email_layout where id = 1",
                new MapSqlParameterSource(), (rs, n) -> new Layout(rs.getString(1), rs.getString(2), rs.getLong(3)));
    }

    public boolean updateLayout(long version, String footerText, String supportEmail, UUID by, Instant now) {
        return jdbc.update("""
                update email_layout set footer_text = :f, support_email = :e, updated_at = :now, updated_by = :by,
                    version = version + 1
                where id = 1 and version = :v""",
                new MapSqlParameterSource("v", version).addValue("f", footerText).addValue("e", supportEmail)
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }
}
