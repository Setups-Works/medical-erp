package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GstMonth")
public record GstMonthResponse(String period, String outputTax, String inputCredit, String cashPayable, LocalDate gstr1Filed,
        LocalDate gstr3bFiled) {
}
