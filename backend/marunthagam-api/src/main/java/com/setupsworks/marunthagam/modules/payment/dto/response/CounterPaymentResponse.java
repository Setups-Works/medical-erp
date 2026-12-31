package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * status: WAITING, PAID, CANCELLED or EXPIRED. kind UPI_QR is scanned inside a UPI app: {@code image} is Razorpay's
 * picture of it (only when asked for), or {@code url} is the upi:// text to draw. kind LINK: {@code url} is a web page.
 */
@Schema(name = "CounterPayment")
public record CounterPaymentResponse(UUID id, String amount, String kind, String url, String image, String status,
        String paymentId, Instant paidAt) {
}
