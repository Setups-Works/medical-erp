package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

/** What the indent list may be narrowed to; every part is optional. */
public record IndentFilter(String status, UUID branchId, String q) {
}
