package com.setupsworks.marunthagam.modules.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.domain.AppUser;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    /** Login lookup across tenants (one email = one user). Needs an RLS exemption when RLS lands (#7). */
    Optional<AppUser> findByEmail(String email);

    /** As {@link #findByEmail}, holding the row until the transaction ends, so sign-ins of one person at the same moment are counted one after another. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from AppUser u where u.email = :email")
    Optional<AppUser> lockByEmail(String email);

    /** As {@link #lockByEmail}, by mobile (E.164); unique like email (ux_app_user_mobile). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from AppUser u where u.mobile = :mobile")
    Optional<AppUser> lockByMobile(String mobile);

    boolean existsByEmail(String email);

    boolean existsByMobile(String mobile);

    List<AppUser> findByTenantId(UUID tenantId);

    long countByTenantIdAndStatus(UUID tenantId, AppUser.Status status);

    java.util.Optional<AppUser> findByIdAndTenantId(UUID id, UUID tenantId);

    /**
     * Active users of the tenant who hold {@code permission} through any of their roles, using the tenant's own
     * permission list for a role when it has one (role_override) and Marunthagam's defaults otherwise. Used to keep at least one
     * person who can manage users (module rule 2) before a deactivation or role change commits.
     */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            select count(distinct u.id) from app_user u
              join user_role ur on ur.user_id = u.id
              left join role_override o on o.tenant_id = u.tenant_id and o.role = ur.role
              join role_permission rp on rp.role = ur.role
                   and rp.tenant_id is not distinct from o.tenant_id
             where u.tenant_id = :tenantId and u.status = 'ACTIVE' and rp.permission_code = :permission""")
    long countActiveWithPermission(UUID tenantId, String permission);

    /** The ids behind {@link #countActiveWithPermission}: the same rule, for addressing notices. */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            select distinct u.id from app_user u
              join user_role ur on ur.user_id = u.id
              left join role_override o on o.tenant_id = u.tenant_id and o.role = ur.role
              join role_permission rp on rp.role = ur.role
                   and rp.tenant_id is not distinct from o.tenant_id
             where u.tenant_id = :tenantId and u.status = 'ACTIVE' and rp.permission_code = :permission""")
    List<UUID> findActiveIdsWithPermission(UUID tenantId, String permission);
}
