package com.setupsworks.meno.modules.identity.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.identity.repository.RoleDefinitionRepository;
import com.setupsworks.meno.modules.notification.api.RecipientRoles;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles for alert choices (ADM-04): names and who holds what, nothing else. Read only. */
@Service
public class RecipientRolesService implements RecipientRoles {

    private final RoleDefinitionRepository roles;
    private final AppUserRepository users;

    RecipientRolesService(RoleDefinitionRepository roles, AppUserRepository users) {
        this.roles = roles;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Role> roles() {
        return roles.findVisible(TenantContext.requireTenantId()).stream()
                .map(r -> new Role(r.getCode(), r.getLabel())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> rolesOf(UUID userId) {
        return users.findByIdAndTenantId(userId, TenantContext.requireTenantId()).map(AppUser::getRoles)
                .orElse(Set.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Contact contactOf(UUID userId) {
        return users.findByIdAndTenantId(userId, TenantContext.requireTenantId()).filter(AppUser::isActive)
                .map(u -> new Contact(u.getEmail(), u.getMobile())).orElse(null);
    }
}
