package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code supplierEmail} null: the supplier has none. {@code emailReady} false: no mail server is set up. */
@Schema(name = "OrderEmails")
public record OrderEmailsResponse(String supplierEmail, boolean emailReady, List<OrderEmailResponse> sent) {
}
