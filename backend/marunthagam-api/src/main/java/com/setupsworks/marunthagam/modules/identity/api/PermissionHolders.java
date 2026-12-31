package com.setupsworks.marunthagam.modules.identity.api;

import java.util.List;
import java.util.UUID;

/** Who to tell: the active people of a business who hold a permission (notices are addressed to people). */
public interface PermissionHolders {

    List<UUID> activeUserIds(UUID tenantId, String permission);
}
