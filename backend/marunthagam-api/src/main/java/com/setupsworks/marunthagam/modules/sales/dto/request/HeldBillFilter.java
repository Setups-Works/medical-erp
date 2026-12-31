package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

/** What the list of held bills is narrowed to; every one is optional. {@code mine}: only the ones this person held. */
public record HeldBillFilter(String status, UUID branchId, String q, boolean mine) {
}
