package com.setupsworks.marunthagam.modules.identity.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * PLT-33 / PLT-34: the people a business's identity provider may sign in, create and switch off. Everything except
 * {@link #emailOwner} works inside the current business only. Someone who holds the break-glass permission can't be
 * switched off from outside.
 */
public interface DirectoryUsers {

    record DirectoryUser(UUID id, String email, String fullName, boolean active) {
    }

    record Page(List<DirectoryUser> items, long total) {
    }

    /** The business that already has this email, if any. */
    Optional<UUID> emailOwner(String email);

    Optional<LoginAccount> signInAccount(String email);

    Optional<DirectoryUser> find(UUID userId);

    /** People of the business, oldest first; {@code email} narrows to that one. */
    Page list(String email, int offset, int limit);

    /** Creates a person who has no password of their own. Throws 409 when the email is taken or the plan is full. */
    DirectoryUser create(String email, String fullName, String role);

    DirectoryUser rename(UUID userId, String fullName);

    DirectoryUser setActive(UUID userId, boolean active);

    /** Whether a role may be given to people who are created from outside. */
    boolean roleAllowed(String role);

    /** Whether the account may still use a password while single sign-on is enforced. */
    boolean mayBreakGlass(java.util.Collection<String> roles);
}
