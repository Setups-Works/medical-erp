package com.setupsworks.marunthagam.modules.platform.service;

import com.setupsworks.marunthagam.security.SecuritySignal;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Stores what the API reports (SEC-07). A fault here is logged and swallowed: it must never break a sign-in. */
@Component
class SecuritySignalListener {

    private static final Logger log = LoggerFactory.getLogger(SecuritySignalListener.class);

    private final SecurityMonitoringService monitoring;

    SecuritySignalListener(SecurityMonitoringService monitoring) {
        this.monitoring = monitoring;
    }

    @EventListener
    void on(SecuritySignal signal) {
        try {
            TenantContext.runAsSystem(() -> monitoring.record(signal.kind(), signal.tenantId(), signal.userId(),
                    signal.ip(), signal.detail()));
        } catch (RuntimeException e) {
            log.error("could not store security signal {}", signal.kind(), e);
        }
    }
}
