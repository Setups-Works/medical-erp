package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.PasswordAccounts;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PasswordAccountService implements PasswordAccounts {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final IdentityProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TenantSecurityPolicyService policies;
    private final com.setupsworks.marunthagam.modules.identity.repository.UserPinStore pins;

    PasswordAccountService(AppUserRepository users, PasswordEncoder passwordEncoder, IdentityProperties properties,
            AuditRecorder audit, Clock clock, TenantSecurityPolicyService policies,
            com.setupsworks.marunthagam.modules.identity.repository.UserPinStore pins) {
        this.pins = pins;
        this.policies = policies;
        this.audit = audit;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ResetTarget> findForReset(String email) {
        return users.findByEmail(AppUser.normalizeEmail(email))
                .filter(AppUser::isActive)
                .map(u -> new ResetTarget(u.getId(), u.getTenantId(), u.getEmail(), u.getFullName()));
    }

    @Override
    @Transactional
    public void changePassword(UUID userId, String rawPassword) {
        AppUser user = users.findById(userId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "IDENTITY_USER_NOT_FOUND", "User not found."));
        // The business's own password rules (PLT-35); the standard minimum length when it has none.
        policies.checkPassword(user.getTenantId(), rawPassword);
        user.changePassword(passwordEncoder.encode(rawPassword), clock.instant());
        // A reset often follows a leaked password: the counter PIN set with it goes too (PLT-10).
        pins.delete(user.getTenantId(), user.getId());
        // Only the reset link calls this today; it runs before a tenant is in the request.
        audit.record(AuditEvent.of(AuditAction.PASSWORD_RESET, AuditEntity.USER, user.getId(),
                user.getFullName() + " reset their password").by(user.getTenantId(), user.getId()));
    }
}
