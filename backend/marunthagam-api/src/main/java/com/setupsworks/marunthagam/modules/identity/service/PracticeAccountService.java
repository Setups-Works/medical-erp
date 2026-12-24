package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;
import com.setupsworks.marunthagam.modules.identity.api.PracticeAccounts;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.domain.Role;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PracticeAccounts}: one account per real person and practice company, on a reserved address nobody can receive. */
@Service
class PracticeAccountService implements PracticeAccounts {

    /** RFC 2606: {@code .invalid} never resolves, so nothing can be delivered and no reset link can arrive. */
    private static final String DOMAIN = "@practice.invalid";

    private final PracticeCompanies companies;
    private final AppUserRepository users;
    private final PasswordEncoder passwords;
    private final AuditRecorder audit;
    private final Clock clock;

    PracticeAccountService(PracticeCompanies companies, AppUserRepository users, PasswordEncoder passwords,
            AuditRecorder audit, Clock clock) {
        this.companies = companies;
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public LoginAccount enter(UUID realUserId, UUID realTenantId) {
        UUID practiceTenantId = companies.open(realTenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT,
                "PRACTICE_NOT_ACTIVE", "Practice mode isn't on. Start practice first."));
        AppUser real = users.findById(realUserId).filter(AppUser::isActive).orElseThrow(() -> new MarunthagamException(
                HttpStatus.FORBIDDEN, "AUTH_ACCOUNT_DISABLED", "This account is disabled."));
        String email = realUserId + "." + practiceTenantId + DOMAIN;
        AppUser user = users.findByEmail(email).orElseGet(() -> {
            AppUser made = users.saveAndFlush(new AppUser(practiceTenantId, email,
                    passwords.encode(UUID.randomUUID().toString()), real.getFullName(), Set.of(Role.OWNER.name()),
                    clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.USER, made.getId(),
                    made.getFullName() + " joined the practice company").by(practiceTenantId, made.getId()));
            return made;
        });
        return CredentialService.toAccount(user);
    }
}
