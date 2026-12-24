package com.setupsworks.marunthagam.modules.fieldsales.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.fieldsales.service.FieldSalesService;
import com.setupsworks.marunthagam.modules.fieldsales.service.FieldVisitService;
import com.setupsworks.marunthagam.modules.fieldsales.service.SalesmanLoginService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Field sales (MOB-02, /wholesale/salesman-orders). The salesman always comes from the login, never from the request. */
@RestController
@RequestMapping(path = "/api/v1/field-sales", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Field sales", description = "A salesman's day: own customers by route, credit, visits and orders. Needs fieldsales.visit.manage and a login "
        + "linked to a salesman (409 FIELD_NOT_LINKED); the team endpoints need fieldsales.team.view, the logins fieldsales.team.manage.")
class FieldSalesController {

    private static final String QTY = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    private static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";

    private final FieldSalesService field;
    private final FieldVisitService visits;
    private final SalesmanLoginService logins;

    FieldSalesController(FieldSalesService field, FieldVisitService visits, SalesmanLoginService logins) {
        this.field = field;
        this.visits = visits;
        this.logins = logins;
    }

    @Operation(operationId = "fieldMe", summary = "Which salesman the login is, their branches and the limits")
    @GetMapping("/me")
    FieldSalesService.Me me() {
        return field.me();
    }

    @Operation(operationId = "fieldDay", summary = "The salesman's customers, and which are on today's routes")
    @GetMapping("/day")
    FieldSalesService.Day day() {
        return field.day();
    }

    @Operation(operationId = "fieldCustomerSheet", summary = "One customer: credit, dues and their usual medicines at their own rates")
    @GetMapping("/customers/{customerId}")
    FieldSalesService.Sheet sheet(@PathVariable UUID customerId, @RequestParam(required = false) UUID branchId) {
        return field.sheet(customerId, branchId);
    }

    @Operation(operationId = "fieldItems", summary = "Search medicines at this customer's rates (2+ letters)")
    @GetMapping("/customers/{customerId}/items")
    FieldSalesService.Items items(@PathVariable UUID customerId, @RequestParam(required = false) UUID branchId, @RequestParam @Size(max = 100) String q) {
        return field.search(customerId, branchId, q);
    }

    @Operation(operationId = "fieldItemNames", summary = "Medicine names for searching on the phone without a connection")
    @GetMapping("/item-names")
    FieldSalesService.ItemNames names() {
        return field.names();
    }

    @Operation(operationId = "fieldQuote", summary = "Price an order now")
    @PostMapping(path = "/customers/{customerId}/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    FieldSalesService.Quote quote(@PathVariable UUID customerId, @Valid @RequestBody QuoteRequest r) {
        return field.quote(customerId, r.branchId(), r.lines().stream().map(l -> new FieldSalesService.AskLine(l.itemId(), l.qty())).toList());
    }

    @Operation(operationId = "recordFieldVisit", summary = "Save a visit, with an order or how it ended",
            description = "The id is made by the client: sending the same visit again returns the first one. With lines it is an order: priced now, placed as a draft "
                    + "sales order with source VISIT. 409 FIELD_RATE_CHANGED (property changes) when a rate or scheme the customer was shown is different now; nothing is "
                    + "saved. 422 FIELD_ITEM_NO_RATE, FIELD_ITEM_NOT_SOLD. visitedAt may be up to meno.fieldsales.late-days old.")
    @PostMapping(path = "/visits", consumes = MediaType.APPLICATION_JSON_VALUE)
    FieldVisitService.Visit record(@Valid @RequestBody VisitRequest r) {
        return visits.record(new FieldVisitService.NewVisit(r.id(), r.customerId(), r.branchId(), r.visitedAt(), r.outcome(), r.notes(),
                Boolean.TRUE.equals(r.takenOffline()), r.expectedDate(), r.lines() == null ? List.of() : r.lines().stream()
                        .map(l -> new FieldVisitService.SeenLine(l.itemId(), l.qty(), l.netRate() == null ? null : new BigDecimal(l.netRate()), l.freeScheme())).toList()));
    }

    @Operation(operationId = "listFieldVisits", summary = "Visits, newest first: your own, or with team=true everyone's")
    @GetMapping("/visits")
    FieldVisitService.VisitPage list(@RequestParam(defaultValue = "false") boolean team, @RequestParam(required = false) UUID salesmanId,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return visits.list(team, salesmanId, customerId, from, to, page, size);
    }

    @Operation(operationId = "getFieldVisit", summary = "One visit with its order lines")
    @GetMapping("/visits/{id}")
    FieldVisitService.Visit get(@PathVariable UUID id) {
        return visits.get(id);
    }

    @Operation(operationId = "withdrawFieldOrder", summary = "Take back an order the office hasn't answered")
    @PostMapping(path = "/visits/{id}/withdraw", consumes = MediaType.APPLICATION_JSON_VALUE)
    FieldVisitService.Visit withdraw(@PathVariable UUID id, @Valid @RequestBody WithdrawRequest r) {
        return visits.withdraw(id, r.reason());
    }

    @Operation(operationId = "fieldTeam", summary = "Every salesman's day: planned, visited, orders and their value")
    @GetMapping("/team")
    FieldVisitService.Team team(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return visits.team(date);
    }

    @Operation(operationId = "listSalesmanLogins", summary = "Which login works as which salesman")
    @GetMapping("/logins")
    SalesmanLoginService.Logins logins() {
        return logins.list();
    }

    @Operation(operationId = "setSalesmanLogin", summary = "Choose the login of a salesman, or none")
    @PutMapping(path = "/logins/{salesmanId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    SalesmanLoginService.Logins setLogin(@PathVariable UUID salesmanId, @Valid @RequestBody LoginRequest r) {
        return logins.set(salesmanId, r.userId());
    }

    @Schema(name = "FieldQuoteRequest")
    record QuoteRequest(@Schema(description = "Leave out when you work at one branch only") UUID branchId, @NotEmpty @Size(max = 1000) @Valid List<QuoteLineRequest> lines) {
    }

    @Schema(name = "FieldQuoteLineRequest")
    record QuoteLineRequest(@NotNull UUID itemId, @NotNull @Pattern(regexp = QTY, message = QTY_MESSAGE) String qty) {
    }

    @Schema(name = "FieldVisitRequest")
    record VisitRequest(@NotNull @Schema(description = "Made by the client (UUID)") UUID id, @NotNull UUID customerId, UUID branchId, @NotNull Instant visitedAt,
            @Size(max = 20) @Schema(description = "A code of outcomes in /me; leave out with an order") String outcome, @Size(max = 300) String notes,
            Boolean takenOffline, LocalDate expectedDate, @Size(max = 1000) @Valid List<VisitLineRequest> lines) {
    }

    @Schema(name = "FieldVisitLineRequest")
    record VisitLineRequest(@NotNull UUID itemId, @NotNull @Pattern(regexp = QTY, message = QTY_MESSAGE) String qty,
            @Pattern(regexp = "^[0-9]{1,7}(\\.[0-9]{1,4})?$") @Schema(description = "The net rate the customer was shown; leave out when none was known") String netRate,
            @Size(max = 60) @Schema(description = "The free-goods offer the customer was shown") String freeScheme) {
    }

    @Schema(name = "FieldWithdrawRequest")
    record WithdrawRequest(@NotBlank @Size(max = 200) String reason) {
    }

    @Schema(name = "SalesmanLoginRequest")
    record LoginRequest(@Schema(description = "Leave out to remove the link") UUID userId) {
    }
}
