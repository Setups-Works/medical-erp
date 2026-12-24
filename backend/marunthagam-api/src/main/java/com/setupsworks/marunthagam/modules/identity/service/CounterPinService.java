package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.CounterPins;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.identity.repository.UserPinStore;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.security.TenantPolicyGate;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counter PIN (PLT-10): a person sets, changes and removes their own (each time proving the password), and the sign-in module checks it when someone switches user at the counter. A person with a passkey, or whose
 * role must have one, has MFA and can't use a PIN. Failed guesses are saved although the call ends in an error, hence {@code noRollbackFor}.
 */
@Service
@Transactional(noRollbackFor = MarunthagamException.class)
public class CounterPinService implements CounterPins {

    private static final Pattern DIGITS = Pattern.compile("^[0-9]+$");

    private final UserPinStore pins;
    private final AppUserRepository users;
    private final TenantFacade tenants;
    private final TenantPolicyGate policies;
    private final PasswordEncoder passwordEncoder;
    private final CounterPinProperties rules;
    private final IdentityProperties identity;
    private final AuditRecorder audit;
    private final Clock clock;
    /** Checked when there is no PIN to check, so the answer takes as long either way. */
    private final String dummyHash;

    CounterPinService(UserPinStore pins, AppUserRepository users, TenantFacade tenants, TenantPolicyGate policies, PasswordEncoder passwordEncoder, CounterPinProperties rules,
            IdentityProperties identity, AuditRecorder audit, Clock clock) {
        this.pins = pins;
        this.users = users;
        this.tenants = tenants;
        this.policies = policies;
        this.passwordEncoder = passwordEncoder;
        this.rules = rules;
        this.identity = identity;
        this.audit = audit;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** {@code allowed} is false for a person with MFA; {@code updatedAt} is null without a PIN. */
    @Schema(name = "CounterPinStatus")
    public record Status(boolean set, boolean allowed, Instant updatedAt, int minLength, int maxLength, int maxAttempts, long lockMinutes) {
    }

    // ---------------------------------------------------------------- my own PIN

    @Transactional(readOnly = true)
    public Status status() {
        return status(me());
    }

    public Status set(String password, String pin) {
        AppUser user = me();
        requirePassword(user, password);
        if (!allowed(user)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_PIN_NOT_ALLOWED", "Your account uses a passkey, so it can't use a counter PIN.");
        }
        if (pin == null || pin.length() < rules.minLength() || pin.length() > rules.maxLength() || !DIGITS.matcher(pin).matches()) {
            String size = rules.minLength() == rules.maxLength() ? String.valueOf(rules.minLength()) : rules.minLength() + " to " + rules.maxLength();
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_PIN_INVALID", "Use " + size + " digits for the PIN.").setProperty("field", "pin");
        }
        boolean had = pins.find(user.getTenantId(), user.getId()).isPresent();
        pins.save(user.getTenantId(), user.getId(), passwordEncoder.encode(pin), clock.instant());
        audit.record(AuditEvent.of(had ? AuditAction.UPDATE : AuditAction.CREATE, AuditEntity.USER, user.getId(),
                user.getFullName() + (had ? " changed their counter PIN" : " set a counter PIN")));
        return status(user);
    }

    /** Nothing to do (and nothing to audit) when there is no PIN. */
    public Status remove(String password) {
        AppUser user = me();
        requirePassword(user, password);
        if (pins.delete(user.getTenantId(), user.getId())) {
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.USER, user.getId(), user.getFullName() + " removed their counter PIN"));
        }
        return status(user);
    }

    private Status status(AppUser user) {
        var pin = pins.find(user.getTenantId(), user.getId());
        return new Status(pin.isPresent(), allowed(user), pin.map(UserPinStore.Pin::updatedAt).orElse(null), rules.minLength(), rules.maxLength(), rules.maxAttempts(),
                rules.lockDuration().toMinutes());
    }

    /** A wrong password counts towards the same lockout as sign-in. Not a 401: the session itself is fine. */
    private void requirePassword(AppUser user, String password) {
        Instant now = clock.instant();
        if (user.isLocked(now)) {
            throw new MarunthagamException(HttpStatus.LOCKED, "IDENTITY_ACCOUNT_LOCKED", "Too many failed attempts. Try again later.");
        }
        if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now, identity.maxFailedAttempts(), identity.lockDuration());
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_PASSWORD_WRONG", "That password is wrong.").setProperty("field", "password");
        }
    }

    private AppUser me() {
        UUID tenantId = TenantContext.requireTenantId();
        return TenantContext.userId().flatMap(users::findById).filter(u -> u.getTenantId().equals(tenantId) && u.isActive())
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "IDENTITY_USER_NOT_FOUND", "User not found."));
    }

    // ---------------------------------------------------------------- switching user

    @Override
    @Transactional(readOnly = true)
    public List<Person> people() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> mfaRoles = policies.policy(tenantId).mfaRoles();
        return pins.owners(tenantId).stream()
                .filter(o -> mfaRoles.isEmpty() || users.findById(o.userId()).map(u -> u.getRoles().stream().noneMatch(mfaRoles::contains)).orElse(false))
                .map(o -> new Person(o.userId(), o.fullName()))
                .toList();
    }

    @Override
    public Result verify(UUID userId, String pin) {
        UUID tenantId = TenantContext.requireTenantId();
        Instant now = clock.instant();
        // The PIN row is locked before the person is read, so a second sign-in at the same moment sees what the first one saved.
        UserPinStore.Pin stored = pins.lock(tenantId, userId).orElse(null);
        AppUser user = stored == null ? null : users.findById(userId).filter(u -> u.getTenantId().equals(tenantId)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(pin, dummyHash);
            return new Result.Invalid();
        }
        if (!user.isActive() || !tenants.isActive(tenantId)) {
            return new Result.Disabled();
        }
        if (!allowed(user)) {
            return new Result.NotAllowed();
        }
        if (user.isLocked(now) || (stored.lockedUntil() != null && stored.lockedUntil().isAfter(now))) {
            return new Result.Locked();
        }
        if (!passwordEncoder.matches(pin, stored.hash())) {
            int failed = stored.failedAttempts() + 1;
            if (failed < rules.maxAttempts()) {
                pins.attempts(tenantId, userId, failed, null);
                return new Result.Invalid();
            }
            pins.attempts(tenantId, userId, 0, now.plus(rules.lockDuration()));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.USER, userId, "Counter PIN of " + user.getFullName() + " locked after wrong attempts"));
            return new Result.Locked();
        }
        pins.attempts(tenantId, userId, 0, null);
        user.recordSuccessfulLogin(now);
        return new Result.Ok(CredentialService.toAccount(user));
    }

    /** No passkey of their own and none required of their role. */
    private boolean allowed(AppUser user) {
        return !pins.hasPasskey(user.getTenantId(), user.getId()) && user.getRoles().stream().noneMatch(policies.policy(user.getTenantId()).mfaRoles()::contains);
    }
}
