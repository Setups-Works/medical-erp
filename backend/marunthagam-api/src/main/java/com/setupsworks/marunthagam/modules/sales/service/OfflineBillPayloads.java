package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.sales.domain.CounterBill;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosBillRequest;
import com.setupsworks.marunthagam.modules.sales.mapper.PosBillMapper;

import jakarta.validation.Validator;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the exact JSON text a computer signed. Text that can't be read gives null or "not known", never an error. */
@Component
class OfflineBillPayloads {

    private static final Pattern MONEY = Pattern.compile("\\d{1,9}(\\.\\d{1,2})?");
    private static final Pattern NUMBER = Pattern.compile("[A-Z0-9/-]{1,16}");

    /**
     * What the counter did offline (DSK-02). {@code priced}: it priced the bill itself, without offers. {@code total}:
     * what it took from the customer, when it knew. {@code docNo}: the number it printed.
     */
    record AtCounter(boolean priced, BigDecimal total, String docNo) {

        static final AtCounter UNKNOWN = new AtCounter(false, null, null);
    }

    private final JsonMapper json;
    private final Validator validator;
    private final PosBillMapper mapper;

    OfflineBillPayloads(JsonMapper json, Validator validator, PosBillMapper mapper) {
        this.json = json;
        this.validator = validator;
        this.mapper = mapper;
    }

    /** What the document says it is; a bill unless it names one of the other kinds. */
    String kind(String payload) {
        try {
            return "RETURN".equals(json.readTree(payload).path("kind").asString("")) ? "RETURN" : "BILL";
        } catch (JacksonException e) {
            return "BILL";
        }
    }

    /** The optional {@code offline} block of the signed payload; anything unreadable counts as not priced offline. */
    AtCounter atCounter(String payload) {
        try {
            JsonNode offline = json.readTree(payload).path("offline");
            String total = offline.path("total").asString("");
            String docNo = offline.path("docNo").asString("");
            return new AtCounter(offline.path("priced").asBoolean(false), MONEY.matcher(total).matches() ? new BigDecimal(total) : null,
                    NUMBER.matcher(docNo).matches() ? docNo : null);
        } catch (JacksonException e) {
            return AtCounter.UNKNOWN;
        }
    }

    /** Null when it is not a bill the counter could have sent. */
    CounterBill bill(String payload) {
        try {
            PosBillRequest request = json.readValue(payload, PosBillRequest.class);
            return request != null && validator.validate(request).isEmpty() ? mapper.toBill(request) : null;
        } catch (JacksonException e) {
            return null;
        }
    }
}
