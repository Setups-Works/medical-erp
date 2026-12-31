package com.setupsworks.marunthagam.security;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Makes a write by an API key safe to repeat (INT-16). With an {@code Idempotency-Key}, the first successful answer is kept for
 * a day; the same call with the same key gets that answer again and nothing happens twice. A call that failed leaves no
 * trace, so it can be tried again. When the server stopped halfway the outcome isn't known, so the key stays taken
 * rather than risk doing the work twice.
 */
@Component
class ApiIdempotency {

    static final String HEADER = "Idempotency-Key";
    static final Duration KEEP = Duration.ofHours(24);
    private static final int MAX_BODY = 1024 * 1024;

    private record Kept(String call, String hash, Integer status, String contentType, String etag, String location,
            byte[] answer) {
    }

    /** A refusal the filter writes; null when the call was handled. */
    record Refusal(int status, String code, String detail) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    ApiIdempotency(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    static boolean applies(HttpServletRequest request) {
        return request.getHeader(HEADER) != null && !List.of("GET", "HEAD", "OPTIONS").contains(request.getMethod());
    }

    Refusal handle(UUID tenantId, UUID clientId, HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String key = request.getHeader(HEADER).trim();
        if (!key.matches("[\\x21-\\x7e]{8,100}")) {
            return new Refusal(400, "API_IDEMPOTENCY_KEY_INVALID", "Use an Idempotency-Key of 8 to 100 letters, digits or signs, for example a UUID.");
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            return new Refusal(413, "API_BODY_TOO_LARGE", "Send at most 1 MB in one call.");
        }
        String call = request.getMethod() + " " + request.getRequestURI();
        String hash = hash(body, request.getHeader(HttpHeaders.IF_MATCH));
        Instant now = clock.instant();
        if (!take(tenantId, clientId, key, call, hash, now)) {
            Kept kept = kept(tenantId, clientId, key);
            if (kept == null) {
                return new Refusal(409, "API_IDEMPOTENCY_IN_PROGRESS", "The first call with this Idempotency-Key just ended. Try again.");
            }
            if (!kept.call().equals(call) || !kept.hash().equals(hash)) {
                return new Refusal(422, "API_IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was used for a different call. Use a new one.");
            }
            if (kept.status() == null) {
                return new Refusal(409, "API_IDEMPOTENCY_IN_PROGRESS", "The first call with this Idempotency-Key isn't finished. Look for the record before you use a new key.");
            }
            replay(kept, response);
            return null;
        }
        ContentCachingResponseWrapper answer = new ContentCachingResponseWrapper(response);
        boolean done = false;
        try {
            chain.doFilter(new Replayable(request, body), answer);
            if (answer.getStatus() / 100 == 2) {
                keep(tenantId, clientId, key, answer);
                done = true;
            }
        } finally {
            if (!done) {
                forget(tenantId, clientId, key);
            }
            answer.copyBodyToResponse();
        }
        return null;
    }

    private boolean take(UUID tenantId, UUID clientId, String key, String call, String hash, Instant now) {
        return TenantContext.callAsSystem(() -> jdbc.update("""
                insert into api_client_request (tenant_id, client_id, idempotency_key, call, body_hash, created_at)
                values (?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, client_id, idempotency_key) do update
                   set call = excluded.call, body_hash = excluded.body_hash, created_at = excluded.created_at, answer_status = null,
                       content_type = null, etag = null, location = null, answer = null
                 where api_client_request.created_at < ?""", tenantId, clientId, key,
                call.length() > 300 ? call.substring(0, 300) : call, hash, Timestamp.from(now),
                Timestamp.from(now.minus(KEEP)))) == 1;
    }

    private Kept kept(UUID tenantId, UUID clientId, String key) {
        return TenantContext.callAsSystem(() -> jdbc.query("""
                select call, body_hash, answer_status, content_type, etag, location, answer from api_client_request
                 where tenant_id = ? and client_id = ? and idempotency_key = ?""",
                (rs, n) -> new Kept(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getBytes(7)),
                tenantId, clientId, key).stream().findFirst().orElse(null));
    }

    private void keep(UUID tenantId, UUID clientId, String key, ContentCachingResponseWrapper answer) {
        TenantContext.runAsSystem(() -> jdbc.update("""
                update api_client_request set answer_status = ?, content_type = ?, etag = ?, location = ?, answer = ?
                 where tenant_id = ? and client_id = ? and idempotency_key = ?""", answer.getStatus(),
                answer.getContentType(), answer.getHeader(HttpHeaders.ETAG), answer.getHeader(HttpHeaders.LOCATION),
                answer.getContentAsByteArray(), tenantId, clientId, key));
    }

    private void forget(UUID tenantId, UUID clientId, String key) {
        TenantContext.runAsSystem(() -> jdbc.update(
                "delete from api_client_request where tenant_id = ? and client_id = ? and idempotency_key = ? and answer_status is null",
                tenantId, clientId, key));
    }

    private static void replay(Kept kept, HttpServletResponse response) throws IOException {
        response.setStatus(kept.status());
        response.setHeader("Idempotent-Replayed", "true");
        if (kept.contentType() != null) {
            response.setContentType(kept.contentType());
        }
        if (kept.etag() != null) {
            response.setHeader(HttpHeaders.ETAG, kept.etag());
        }
        if (kept.location() != null) {
            response.setHeader(HttpHeaders.LOCATION, kept.location());
        }
        response.getOutputStream().write(kept.answer() == null ? new byte[0] : kept.answer());
    }

    @Scheduled(cron = "${meno.developer.request-purge-cron:0 20 * * * *}", zone = "Asia/Kolkata")
    void purge() {
        TenantContext.runAsSystem(() -> jdbc.update("delete from api_client_request where created_at < ?",
                Timestamp.from(clock.instant().minus(KEEP))));
    }

    private static String hash(byte[] body, String ifMatch) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((ifMatch == null ? "" : ifMatch).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            return HexFormat.of().formatHex(digest.digest(body));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    /** The request with its body, which was already read once. */
    private static final class Replayable extends HttpServletRequestWrapper {

        private final byte[] body;

        Replayable(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    return in.read(b, off, len);
                }

                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("The body is already here.");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
