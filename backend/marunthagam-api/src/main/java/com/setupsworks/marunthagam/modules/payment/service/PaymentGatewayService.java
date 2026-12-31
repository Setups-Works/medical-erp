package com.setupsworks.marunthagam.modules.payment.service;

import java.time.Clock;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentGatewayConnection;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentGatewayWebhook;
import com.setupsworks.marunthagam.modules.payment.dto.request.ConnectPaymentGatewayRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.PaymentGatewayResponse;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayConnectionRepository;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayWebhookRepository;
import com.setupsworks.marunthagam.modules.payment.service.RazorpayClient.Keys;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** ADM-01: connect and test the business's own payment-link provider. The counter's links are CounterPaymentService's. */
@Service
public class PaymentGatewayService {

    private final PaymentGatewayConnectionRepository connections;
    private final PaymentGatewayWebhookRepository webhooks;
    private final RazorpayClient razorpay;
    private final SensitiveFieldCipher cipher;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    PaymentGatewayService(PaymentGatewayConnectionRepository connections, PaymentGatewayWebhookRepository webhooks,
            RazorpayClient razorpay, SensitiveFieldCipher cipher, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock) {
        this.connections = connections;
        this.webhooks = webhooks;
        this.razorpay = razorpay;
        this.cipher = cipher;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    public PaymentGatewayResponse status() {
        UUID tenantId = TenantContext.requireTenantId();
        return tx.execute(s -> connections.findByTenantId(tenantId).map(c -> {
            PaymentGatewayWebhook hook = webhooks.findByTenantId(tenantId).orElse(null);
            return new PaymentGatewayResponse(true, c.isEnabled(), c.getKeyId(), c.getLastOkAt(), c.getLastError(),
                    hook == null ? null : GatewayWebhookService.path(hook.getId()),
                    hook == null ? null : hook.getLastEventAt());
        }).orElse(new PaymentGatewayResponse(false, false, null, null, null, null, null)));
    }

    public PaymentGatewayResponse connect(ConnectPaymentGatewayRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        tx.executeWithoutResult(s -> {
            connections.lock("payment_gateway:" + tenantId);
            PaymentGatewayConnection connection = connections.findByTenantId(tenantId)
                    .orElseGet(() -> new PaymentGatewayConnection(tenantId));
            connection.connect(in.keyId(), in.keySecret().strip(), cipher, in.enabled(),
                    TenantContext.userId().orElse(null), clock.instant());
            connections.saveAndFlush(connection);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, connection.getId(),
                    "Changed the payment link connection"));
        });
        return status();
    }

    /** Tries the saved keys. Nothing is created at the provider. */
    public PaymentGatewayResponse test() {
        UUID tenantId = TenantContext.requireTenantId();
        boolean accepted = razorpay.accepts(keys(tenantId));
        tx.executeWithoutResult(s -> connections.findByTenantId(tenantId).ifPresent(c -> {
            if (accepted) {
                c.worked(clock.instant());
            } else {
                c.failed("The payment provider refused these keys or could not be reached.");
            }
            connections.saveAndFlush(c);
        }));
        return status();
    }

    /** The key id when the provider is switched on; null when it isn't. */
    String enabledKeyId(UUID tenantId) {
        return tx.execute(s -> connections.findByTenantId(tenantId).filter(PaymentGatewayConnection::isEnabled)
                .map(PaymentGatewayConnection::getKeyId).orElse(null));
    }

    /** The saved keys, opened. */
    Keys keys(UUID tenantId) {
        return tx.execute(s -> connections.findByTenantId(tenantId)
                .map(c -> new Keys(c.getKeyId(), c.openSecret(cipher)))
                .orElseThrow(() -> PaymentErrors.conflict("PAYMENT_GATEWAY_NOT_CONNECTED", "Save the keys first.")));
    }
}
