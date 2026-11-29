package com.setupsworks.meno.modules.audit.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.audit.domain.AuditMasker;
import com.setupsworks.meno.modules.audit.repository.AuditLogStore;
import com.setupsworks.meno.security.TenantContext;

import jakarta.servlet.http.HttpServletRequest;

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
    private final JsonMapper json;
    private final Clock clock;

    AuditRecorderService(AuditLogStore store, JsonMapper json, Clock clock) {
        this.store = store;
        this.json = json;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(AuditEvent e) {
        UUID tenantId = e.tenantId() != null ? e.tenantId() : TenantContext.requireTenantId();
        UUID userId = e.userId() != null ? e.userId() : TenantContext.userId().orElse(null);
        store.insert(new AuditLogStore.Row(Uuids.v7(), tenantId, userId, e.action().name(), e.entityType().name(),
                e.entityId(), truncate(e.summary(), 300), toJson(e.before()), toJson(e.after()), clientIp(),
                clock.instant()));
    }

    private String toJson(Object values) {
        if (values == null) {
            return null;
        }
        Map<String, Object> map = json.convertValue(values, MAP);
        return json.writeValueAsString(AuditMasker.mask(map));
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
