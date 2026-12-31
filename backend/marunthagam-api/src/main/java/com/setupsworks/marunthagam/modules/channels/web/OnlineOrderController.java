package com.setupsworks.marunthagam.modules.channels.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.channels.service.ChannelService;
import com.setupsworks.marunthagam.modules.channels.service.Details;
import com.setupsworks.marunthagam.modules.channels.service.IntakeService;
import com.setupsworks.marunthagam.modules.channels.service.OnlineOrderService;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/online-orders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Online orders", description = "Orders from the order page, WhatsApp, marketplaces and online shops (OMN-02..04, INT-06).")
class OnlineOrderController {

    @Schema(name = "OnlineLineEdit")
    record LineEdit(@NotBlank @Size(max = 200) String text, UUID itemId, @DecimalMin(value = "0", inclusive = false) @DecimalMax("100000") BigDecimal qty) {
    }

    @Schema(name = "OnlineLinesRequest")
    record LinesRequest(@NotEmpty List<@Valid @NotNull LineEdit> lines) {
    }

    @Schema(name = "OnlineRejectRequest")
    record RejectRequest(@NotBlank @Size(max = 200) String reason) {
    }

    @Schema(name = "OnlineStepRequest")
    record StepRequest(@NotBlank @Pattern(regexp = "READY|DISPATCHED|COMPLETED|CANCELLED") String status) {
    }

    @Schema(name = "OnlineChannelRequest")
    record ChannelRequest(boolean enabled, @NotNull UUID branchId, boolean rxAlways, boolean rulesConfirmed, @Size(max = 500) String stockFeedUrl,
            @Size(max = 60) @Pattern(regexp = "^$|^[A-Za-z][A-Za-z0-9-]*$") String authHeader, @Size(max = 500) String key) {
    }

    @Schema(name = "OnlineListingRequest")
    record ListingRequest(@NotNull UUID itemId, @NotBlank @Size(max = 80) @Pattern(regexp = "\\S(.*\\S)?") String externalSku) {
    }

    @Schema(name = "OnlineIntakeLine")
    record IntakeLine(@Size(max = 80) String sku, @Size(max = 200) String name,
            @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("100000") BigDecimal qty) {
    }

    @Schema(name = "OnlineIntakeRequest")
    record IntakeRequest(@NotBlank @Size(max = 30) String channel, @NotBlank @Size(max = 120) String externalRef,
            @NotBlank @Size(max = 100) String customerName, @Size(max = 20) String customerPhone, @Size(max = 500) String address,
            @Size(max = 1000) String note, @NotEmpty List<@Valid @NotNull IntakeLine> lines) {
    }

    private final OnlineOrderService orders;
    private final ChannelService channels;
    private final IntakeService intake;

    OnlineOrderController(OnlineOrderService orders, ChannelService channels, IntakeService intake) {
        this.orders = orders;
        this.channels = channels;
        this.intake = intake;
    }

    @Operation(operationId = "listOnlineOrders", summary = "Online orders, newest first")
    @GetMapping
    OnlineOrderService.Page list(@RequestParam(required = false) @Size(max = 12) String status, @RequestParam(required = false) @Size(max = 30) String channel,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return orders.list(status, channel, page, size);
    }

    @Operation(operationId = "getOnlineOrder", summary = "One order")
    @GetMapping("/{id}")
    OnlineOrderService.Detail get(@PathVariable UUID id) {
        return orders.get(id);
    }

    @Operation(operationId = "matchOnlineOrder", summary = "Match the lines to medicines", description = "Only while the order is NEW. If-Match = version.")
    @PutMapping("/{id}/lines")
    OnlineOrderService.Detail lines(@PathVariable UUID id, @Valid @RequestBody LinesRequest r, @RequestHeader(HttpHeaders.IF_MATCH) String match) {
        return orders.edit(id, r.lines().stream().map(l -> new OnlineOrderService.LineEdit(l.text(), l.itemId(), l.qty())).toList(), Versions.fromIfMatch(match));
    }

    @Operation(operationId = "acceptOnlineOrder", summary = "Accept: make the draft bill at the counter", description = "422 ONLINE_LINES_UNMATCHED. If-Match = version.")
    @PostMapping("/{id}/accept")
    OnlineOrderService.Detail accept(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String match) {
        return orders.accept(id, Versions.fromIfMatch(match));
    }

    @Operation(operationId = "rejectOnlineOrder", summary = "Turn a new order down")
    @PostMapping("/{id}/reject")
    OnlineOrderService.Detail reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest r, @RequestHeader(HttpHeaders.IF_MATCH) String match) {
        return orders.reject(id, r.reason(), Versions.fromIfMatch(match));
    }

    @Operation(operationId = "moveOnlineOrder", summary = "Ready, dispatched, completed or cancelled")
    @PostMapping("/{id}/status")
    OnlineOrderService.Detail step(@PathVariable UUID id, @Valid @RequestBody StepRequest r, @RequestHeader(HttpHeaders.IF_MATCH) String match) {
        return orders.advance(id, r.status(), Versions.fromIfMatch(match));
    }

    @Operation(operationId = "getOnlinePrescription", summary = "The prescription the customer sent")
    @GetMapping(path = "/{id}/prescription", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> prescription(@PathVariable UUID id) {
        StoredFileContent file = orders.prescription(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.info().kind().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"prescription\"").header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(file.bytes());
    }

    @Operation(operationId = "listOnlineChannels", summary = "The channels and their settings")
    @GetMapping("/channels")
    ChannelService.Channels channels() {
        return channels.list();
    }

    @Operation(operationId = "saveOnlineChannel", summary = "Switch a channel on or off and set it up", description = "If-Match = version (0 for a new one).")
    @PutMapping("/channels/{code}")
    ChannelService.Channels save(@PathVariable @Size(max = 30) String code, @Valid @RequestBody ChannelRequest r,
            @RequestHeader(HttpHeaders.IF_MATCH) String match) {
        return channels.save(code, new ChannelService.Save(r.enabled(), r.branchId(), r.rxAlways(), r.rulesConfirmed(), r.stockFeedUrl(), r.authHeader(), r.key()),
                Versions.fromIfMatch(match));
    }

    @Operation(operationId = "listOnlineListings", summary = "Medicines listed on a channel")
    @GetMapping("/channels/{code}/items")
    List<ChannelService.Item> items(@PathVariable @Size(max = 30) String code) {
        return channels.items(code);
    }

    @Operation(operationId = "listOnlineItem", summary = "List a medicine under the channel's own code")
    @PutMapping("/channels/{code}/items")
    List<ChannelService.Item> list(@PathVariable @Size(max = 30) String code, @Valid @RequestBody ListingRequest r) {
        return channels.listItem(code, r.itemId(), r.externalSku());
    }

    @Operation(operationId = "unlistOnlineItem", summary = "Take a medicine off a channel")
    @DeleteMapping("/channels/{code}/items/{itemId}")
    List<ChannelService.Item> unlist(@PathVariable @Size(max = 30) String code, @PathVariable UUID itemId) {
        return channels.unlistItem(code, itemId);
    }

    @Operation(operationId = "pushOnlineStock", summary = "Send the stock to the channel now")
    @PostMapping("/channels/{code}/push-stock")
    ChannelService.Channels push(@PathVariable @Size(max = 30) String code) {
        return channels.push(code);
    }

    @Operation(operationId = "getOnlineStockFeed", summary = "Available quantity of the listed medicines")
    @GetMapping("/stock-feed")
    ChannelService.StockFeed feed(@RequestParam @Size(max = 30) String channel) {
        return channels.feed(channel);
    }

    @Operation(operationId = "sendOnlineOrder", summary = "Send an order (connectors)", description = "The same channel and externalRef again returns the first order.")
    @PostMapping("/intake")
    ResponseEntity<IntakeService.Taken> intake(@Valid @RequestBody IntakeRequest r) {
        var taken = intake.api(new IntakeService.Incoming(r.channel(), r.externalRef(), new Details(r.customerName(), r.customerPhone(), r.address(), r.note()),
                r.lines().stream().map(l -> new IntakeService.IncomingLine(l.sku(), null, l.name(), l.qty())).toList(), null));
        return ResponseEntity.status(taken.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(taken);
    }

    @Operation(operationId = "getSentOnlineOrder", summary = "The status of an order you sent")
    @GetMapping("/intake/{externalRef}")
    IntakeService.Taken sent(@PathVariable @Size(max = 120) String externalRef, @RequestParam @Size(max = 30) String channel) {
        return intake.status(channel, externalRef);
    }
}
