package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A service on the bill as priced (POS-26). */
@Schema(name = "PosServiceView")
public record PosServiceResponse(UUID serviceId, String name, String sacCode, String qty, String rate, String taxable,
        String gstRate, String gst, String total) {
}
