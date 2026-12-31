package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.sales.service.OfflineBillService;
import com.setupsworks.marunthagam.modules.sales.service.OfflineBillService.AtCounter;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewBill;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Received;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Tag(name = "Offline bills")
@RestController
@RequestMapping(path = "/api/v1/pos/offline-bills", produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
class OfflineBillController {

    private final OfflineBillService service;
    private final JsonMapper json;
    private final Validator validator;

    OfflineBillController(OfflineBillService service, JsonMapper json, Validator validator) {
        this.service = service;
        this.json = json;
        this.validator = validator;
    }

    @Schema(name = "OfflineBillSend")
    record SendRequest(@NotNull UUID deviceId, @NotNull UUID key, @NotNull Instant issuedAt,
            @NotBlank @Size(max = 100000) String payload, @NotBlank @Size(max = 200) String signature) {
    }

    @Schema(name = "OfflineBillDismiss")
    record DismissRequest(@NotBlank @Size(max = 300) String resolution) {
    }

    @Schema(name = "OfflineBill")
    record View(UUID id, UUID deviceId, Instant issuedAt, Instant receivedAt, String status, String reasonCode,
            String reasonText, String docNo, boolean retryable, String resolution, String kind) {
    }

    @Schema(name = "OfflineBillList")
    record Views(List<View> items) {
    }

    @Operation(summary = "Send one bill made offline",
            description = "payload is the POS bill request as the exact JSON text the device signed, with an optional offline {priced,total,docNo} block: a bill priced offline gets no offers, a different server total quarantines it, and docNo is the number the computer printed from its own series. With kind RETURN it is a sales return taken offline: {kind,branchId,invoiceId or billKey,reasonCode,returnLines[{lineNo,qty,saleable}],offline{total,docNo}}, refunded in cash; it needs returns.sales.manage. Replays return the same result.")
    @ApiResponse(responseCode = "200", description = "POSTED, or QUARANTINED with the reason")
    @PostMapping
    View sendOfflineBill(@Valid @RequestBody SendRequest body) {
        return view(service.receive(new Envelope(body.deviceId(), body.key(), body.issuedAt(), body.payload(),
                body.signature(), kind(body.payload())), read(body.payload()), atCounter(body.payload())));
    }

    @Operation(summary = "Offline bills by status")
    @ApiResponse(responseCode = "200", description = "Newest first, at most 200")
    @GetMapping
    Views listOfflineBills(@RequestParam(defaultValue = "QUARANTINED") @Pattern(regexp = "POSTED|QUARANTINED|DISMISSED") String status) {
        return new Views(service.list(status).stream().map(OfflineBillController::view).toList());
    }

    @Operation(summary = "Post a quarantined bill after review", description = "Never for a failed signature.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "422", description = "SYNC_OFFLINE_BILL_* or the rule the bill still breaks")
    @PostMapping("/{id}/retry")
    View retryOfflineBill(@PathVariable UUID id) {
        return view(service.retry(id, new OfflineBillService.NewBillReader() {
            @Override
            public NewBill read(String payload) {
                return OfflineBillController.this.read(payload);
            }

            @Override
            public AtCounter atCounter(String payload) {
                return OfflineBillController.this.atCounter(payload);
            }
        }));
    }

    @Operation(summary = "Set a quarantined bill aside for good, saying why")
    @ApiResponse(responseCode = "200", description = "Dismissed")
    @PostMapping("/{id}/dismiss")
    View dismissOfflineBill(@PathVariable UUID id, @Valid @RequestBody DismissRequest body) {
        return view(service.dismiss(id, body.resolution().strip()));
    }

    private static final java.util.regex.Pattern MONEY = java.util.regex.Pattern.compile("\\d{1,9}(\\.\\d{1,2})?");

    private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("[A-Z0-9/-]{1,16}");

    /** What the document says it is; a bill unless it names one of the other kinds. */
    private String kind(String payload) {
        try {
            return "RETURN".equals(json.readTree(payload).path("kind").asString("")) ? "RETURN" : "BILL";
        } catch (JacksonException e) {
            return "BILL";
        }
    }

    /** The optional {@code offline} block of the signed payload; anything unreadable counts as not priced offline. */
    private AtCounter atCounter(String payload) {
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

    private NewBill read(String payload) {
        try {
            PosController.PosBillRequest request = json.readValue(payload, PosController.PosBillRequest.class);
            Set<?> problems = request == null ? Set.of(1) : validator.validate(request);
            return problems.isEmpty() ? request.toBill() : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private static View view(Received r) {
        return new View(r.id(), r.deviceId(), r.issuedAt(), r.receivedAt(), r.status(), r.reasonCode(), r.reasonText(),
                r.docNo(), r.status().equals("QUARANTINED") && r.signatureOk(), r.resolution(), r.kind());
    }
}
