package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.UUID;

/**
 * Whether GST a branch pays on its purchases is input tax credit or part of the cost. A composition or unregistered
 * company takes no credit (CGST Act s.10(4), s.16(1)). The caller stores the answer on the posted document, so a later
 * change of registration never restates it.
 */
public interface InputTaxCredit {

    boolean claims(UUID tenantId, UUID branchId);
}
