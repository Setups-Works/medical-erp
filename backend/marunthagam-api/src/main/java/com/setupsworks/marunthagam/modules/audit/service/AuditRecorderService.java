package com.setupsworks.marunthagam.modules.audit.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.audit.domain.AuditMasker;
import com.setupsworks.marunthagam.modules.audit.repository.AuditBranchStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link AuditRecorder}: masks the values, stamps who / when / from where, and inserts in the caller's transaction
 * (so a rolled-back change leaves no entry). The IP is Tomcat's remote address, the same one the rate limiter uses.
 */
@Service
class AuditRecorderService implements AuditRecorder {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };

    private final AuditLogStore store;
    private final AuditBranchStore branches;
    private final JsonMapper json;
    private final Clock clock;

    AuditRecorderService(AuditLogStore store, AuditBranchStore branches, JsonMapper json, Clock clock) {
        this.store = store;
        this.branches = branches;
        this.json = json;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(AuditEvent e) {
        UUID tenantId = e.tenantId() != null ? e.tenantId() : TenantContext.requireTenantId();
        UUID userId = e.userId() != null ? e.userId() : TenantContext.userId().orElse(null);
        store.insert(new AuditLogStore.Row(Uuids.v7(), tenantId, userId, e.action().name(), e.entityType().name(),
                e.entityId(), summary(e), toJson(e.before()), toJson(e.after()), clientIp(),
                clock.instant(), branch(tenantId, e)));
    }

    @Override
    @Transactional
    public void recordAll(List<AuditEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        String ip = clientIp();
        Instant at = clock.instant();
        UUID currentTenant = null;
        UUID currentUser = null;
        List<AuditLogStore.Row> rows = new ArrayList<>(events.size());
        for (AuditEvent e : events) {
            if (e.tenantId() == null && currentTenant == null) {
                currentTenant = TenantContext.requireTenantId();
                currentUser = TenantContext.userId().orElse(null);
            }
            rows.add(new AuditLogStore.Row(Uuids.v7(), e.tenantId() != null ? e.tenantId() : currentTenant,
                    e.userId() != null ? e.userId() : currentUser, e.action().name(), e.entityType().name(),
                    e.entityId(), summary(e), toJson(e.before()), toJson(e.after()), ip, at,
                    branch(e.tenantId() != null ? e.tenantId() : currentTenant, e)));
        }
        store.insertAll(rows);
    }

    /** The record's own branch, or the one the change names; a move between two branches shows under the sending one. */
    private UUID branch(UUID tenantId, AuditEvent e) {
        return branches.branchOf(tenantId, e.entityType().name(), e.entityId(), named(e.after()) != null ? named(e.after()) : named(e.before()));
    }

    private static Object named(Object values) {
        return values instanceof Map<?, ?> m ? m.get("branchId") : null;
    }

    private String toJson(Object values) {
        if (values == null) {
            return null;
        }
        Map<String, Object> map = json.convertValue(values, MAP);
        return json.writeValueAsString(AuditMasker.mask(map));
    }

    /** What an API key did carries the key's name, since the person beside it only made the key (ADM-12). */
    private static String summary(AuditEvent e) {
        String key = SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                ? jwt.getToken().getClaimAsString(JwtTokenService.CLAIM_API_CLIENT_NAME) : null;
        if (key == null) {
            return truncate(e.summary(), 300);
        }
        String suffix = " (API key " + key + ")";
        return truncate(e.summary(), 300 - suffix.length()) + suffix;
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return truncate(request.getRemoteAddr(), 45);
        }
        return null;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
