package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The size of a cheque leaf and where each part is printed on it, in mm from the top left corner. */
@Embeddable
public record ChequeLayout(
        @Column(name = "width_mm", nullable = false) BigDecimal widthMm,
        @Column(name = "height_mm", nullable = false) BigDecimal heightMm,
        @Column(name = "date_x", nullable = false) BigDecimal dateX,
        @Column(name = "date_y", nullable = false) BigDecimal dateY,
        @Column(name = "payee_x", nullable = false) BigDecimal payeeX,
        @Column(name = "payee_y", nullable = false) BigDecimal payeeY,
        @Column(name = "words_x", nullable = false) BigDecimal wordsX,
        @Column(name = "words_y", nullable = false) BigDecimal wordsY,
        @Column(name = "amount_x", nullable = false) BigDecimal amountX,
        @Column(name = "amount_y", nullable = false) BigDecimal amountY,
        @Column(name = "crossing_x", nullable = false) BigDecimal crossingX,
        @Column(name = "crossing_y", nullable = false) BigDecimal crossingY,
        @Column(name = "date_format", nullable = false) String dateFormat) {
}
