package com.setupsworks.marunthagam.modules.auth.service;

import com.setupsworks.marunthagam.modules.identity.api.DirectoryUsers;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** PLT-33 enforce-SSO: whether a correct password is still enough for this person. */
@Component
class SsoPolicy {

    private final JdbcTemplate jdbc;
    private final DirectoryUsers users;

    SsoPolicy(JdbcTemplate jdbc, DirectoryUsers users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    boolean passwordAllowed(LoginAccount account) {
        boolean enforced = !jdbc.queryForList("select 1 from sso_config where tenant_id = ? and enabled and enforced", account.tenantId()).isEmpty();
        return !enforced || users.mayBreakGlass(account.roles());
    }
}
