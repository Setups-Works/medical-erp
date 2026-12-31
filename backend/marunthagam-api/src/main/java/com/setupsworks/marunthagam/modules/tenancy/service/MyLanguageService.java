package com.setupsworks.marunthagam.modules.tenancy.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The language a person sees Marunthagam in (PLT-18): their own choice, else the business's, else the first in the list. No permission: each person sees and changes only their own. */
@Service
public class MyLanguageService {

    static final String LIST = "language";

    @Schema(name = "LanguageChoice")
    public record Choice(String code, String label) {
    }

    @Schema(name = "MyLanguage", description = "language: the one in force. own: the person's own choice, absent when they follow the business.")
    public record MyLanguage(String language, String own, String business, List<Choice> choices) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final LookupLists lookups;
    private final Clock clock;

    MyLanguageService(NamedParameterJdbcTemplate jdbc, LookupLists lookups, Clock clock) {
        this.jdbc = jdbc;
        this.lookups = lookups;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MyLanguage get() {
        List<Choice> choices = lookups.options(LIST).stream().map(o -> new Choice(o.code(), o.label())).toList();
        String first = choices.isEmpty() ? null : choices.getFirst().code();
        String business = offered(one("select language from tenant where id = :tenantId"), choices, first);
        // A language taken off the list later falls back, so nobody is stuck.
        String own = offered(one("select language from user_language where tenant_id = :tenantId and user_id = :userId"), choices, null);
        return new MyLanguage(own == null ? business : own, own, business, choices);
    }

    /** {@code null} goes back to the business's language. */
    @Transactional
    public MyLanguage set(String language) {
        if (language == null) {
            jdbc.update("delete from user_language where tenant_id = :tenantId and user_id = :userId", scope());
            return get();
        }
        if (!lookups.contains(LIST, language)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_OPTION_INVALID", "Choose one of the languages shown.").setProperty("field", "language");
        }
        jdbc.update("""
                insert into user_language (tenant_id, user_id, language, updated_at) values (:tenantId, :userId, :language, :now)
                on conflict (tenant_id, user_id) do update set language = excluded.language, updated_at = excluded.updated_at""",
                scope().addValue("language", language).addValue("now", Timestamp.from(clock.instant())));
        return get();
    }

    private String one(String sql) {
        // A column that is null (no language set) is a normal answer; findFirst alone would throw on it.
        return jdbc.queryForList(sql, scope(), String.class).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private static String offered(String code, List<Choice> choices, String otherwise) {
        return choices.stream().map(Choice::code).filter(c -> c.equals(code)).findFirst().orElse(otherwise);
    }

    private static MapSqlParameterSource scope() {
        UUID userId = TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Please sign in."));
        return new MapSqlParameterSource("tenantId", TenantContext.requireTenantId()).addValue("userId", userId);
    }
}
