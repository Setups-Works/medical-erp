package com.setupsworks.meno.modules.auth.service;

import java.util.UUID;

import com.setupsworks.meno.modules.identity.api.LoginAccount;
import com.setupsworks.meno.modules.identity.api.PracticeAccounts;
import com.setupsworks.meno.security.JwtTokenService;
import com.setupsworks.meno.security.JwtTokenService.AccessToken;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Opens the practice company (AUT-12) for a signed-in person: a short access token for it and nothing else. The
 * refresh cookie stays the real business's, so leaving practice, or signing out, needs nothing special.
 */
@Component
public class PracticeSignInService {

    static final String VIEW = "tenancy.practice.view";

    public record Entered(LoginAccount account, AccessToken token) {
    }

    private final PracticeAccounts accounts;
    private final PermissionChecker permissions;
    private final JwtTokenService tokens;

    PracticeSignInService(PracticeAccounts accounts, PermissionChecker permissions, JwtTokenService tokens) {
        this.accounts = accounts;
        this.permissions = permissions;
        this.tokens = tokens;
    }

    public Entered enter() {
        permissions.require(VIEW);
        UUID tenant = TenantContext.requireTenantId();
        UUID user = TenantContext.userId().orElseThrow();
        LoginAccount account = TenantContext.callAsSystem(() -> accounts.enter(user, tenant));
        return new Entered(account, tokens.issue(account.userId(), account.tenantId(), account.email(),
                account.roles().stream().sorted().toList()));
    }
}
