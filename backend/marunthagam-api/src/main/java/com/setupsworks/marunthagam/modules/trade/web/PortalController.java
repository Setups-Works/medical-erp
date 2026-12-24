package com.setupsworks.marunthagam.modules.trade.web;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.trade.service.PortalAccessService;
import com.setupsworks.marunthagam.modules.trade.service.PortalOrderService;
import com.setupsworks.marunthagam.modules.trade.service.PortalProperties;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The retailer portal (WHS-10). No Marunthagam account: a one-time link sets a password, then an HttpOnly, SameSite=Strict
 * cookie sent only to this path is the session. Which business and customer it is for comes from that session alone.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/public/portal", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Retailer portal", description = "A distributor's customer orders in the browser. Signed in by the meno_portal cookie; 401 PORTAL_SIGN_IN_REQUIRED without it.")
class PortalController {

    static final String COOKIE = "meno_portal";
    private static final String PATH = "/api/v1/public/portal";

    private final PortalAccessService access;
    private final PortalOrderService orders;
    private final PortalProperties properties;

    PortalController(PortalAccessService access, PortalOrderService orders, PortalProperties properties) {
        this.access = access;
        this.orders = orders;
        this.properties = properties;
    }

    @Schema(name = "PortalPasswordRequest")
    record PasswordRequest(@NotBlank @Size(max = 72) String password) {
    }

    @Schema(name = "PortalSignInRequest")
    record SignInRequest(@NotBlank @Size(max = 30) String shopCode, @NotBlank @Size(max = 72) String password) {
    }

    @Schema(name = "PortalLineRequest")
    record LineRequest(@NotNull UUID itemId, @NotBlank @Size(max = 10) String qty) {
    }

    @Schema(name = "PortalQuoteRequest")
    record QuoteRequest(@NotEmpty List<@Valid @NotNull LineRequest> lines) {
    }

    @Schema(name = "PortalOrderRequest")
    record OrderRequest(LocalDate expectedDate, @Size(max = 400) String notes, @NotBlank @Size(max = 64) String quoteRef,
            @NotEmpty List<@Valid @NotNull LineRequest> lines) {
    }

    @Schema(name = "PortalWithdrawRequest")
    record WithdrawRequest(@NotBlank @Size(max = 200) String reason) {
    }

    @Operation(operationId = "viewPortalLink", summary = "What a one-time link is for", description = "404 PORTAL_LINK_INVALID when unknown, used or expired.")
    @GetMapping("/links/{token}")
    PortalAccessService.LinkView link(@PathVariable @Size(max = 100) String token) {
        return access.link(token);
    }

    @Operation(operationId = "usePortalLink", summary = "Choose a password and sign in", description = "The link works once. Signs out every other device.")
    @PostMapping(path = "/links/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PortalOrderService.Me> useLink(@PathVariable @Size(max = 100) String token, @Valid @RequestBody PasswordRequest r) {
        return signedIn(access.useLink(token, r.password()));
    }

    @Operation(operationId = "portalSignIn", summary = "Sign in with the shop code", description = "401 PORTAL_SIGN_IN_WRONG, 423 PORTAL_LOCKED.")
    @PostMapping(path = "/sign-in", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PortalOrderService.Me> signIn(@Valid @RequestBody SignInRequest r) {
        return signedIn(access.signIn(r.shopCode(), r.password()));
    }

    @Operation(operationId = "portalSignOut", summary = "Sign out")
    @PostMapping("/sign-out")
    ResponseEntity<Void> signOut(@Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        access.signOut(token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    @Operation(operationId = "portalMe", summary = "Who is signed in")
    @GetMapping("/me")
    PortalOrderService.Me me(@Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.me(access.require(token));
    }

    @Operation(operationId = "portalItems", summary = "Search the distributor's medicines", description = "At the retailer's own rate, discount and scheme, with stock.")
    @GetMapping("/items")
    PortalOrderService.Items items(@RequestParam(required = false) @Size(max = 100) String q,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.items(access.require(token), q);
    }

    @Operation(operationId = "portalQuote", summary = "Price a basket")
    @PostMapping(path = "/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    PortalOrderService.Quote quote(@Valid @RequestBody QuoteRequest r,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.quote(access.require(token), lines(r.lines()));
    }

    @Operation(operationId = "placePortalOrder", summary = "Place an order", description = "Arrives as a draft in the distributor's Retailer orders. 409 TRADE_RATE_CHANGED when a price changed since the quote. Repeating the Idempotency-Key returns the first order.")
    @PostMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PortalOrderService.Order place(@Valid @RequestBody OrderRequest r,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.place(access.require(token), new PortalOrderService.NewOrder(r.expectedDate(), r.notes(), r.quoteRef(), lines(r.lines())), key);
    }

    @Operation(operationId = "listPortalOrders", summary = "The retailer's orders, newest first")
    @GetMapping("/orders")
    PortalOrderService.OrderPage list(@RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.orders(access.require(token), page, size);
    }

    @Operation(operationId = "getPortalOrder", summary = "One order with its lines")
    @GetMapping("/orders/{id}")
    PortalOrderService.Order order(@PathVariable UUID id, @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.order(access.require(token), id);
    }

    @Operation(operationId = "withdrawPortalOrder", summary = "Take back an order the distributor hasn't answered", description = "409 PORTAL_ORDER_ANSWERED.")
    @PostMapping(path = "/orders/{id}/withdraw", consumes = MediaType.APPLICATION_JSON_VALUE)
    PortalOrderService.Order withdraw(@PathVariable UUID id, @Valid @RequestBody WithdrawRequest r,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.withdraw(access.require(token), id, r.reason());
    }

    @Operation(operationId = "portalOutstanding", summary = "What the retailer owes")
    @GetMapping("/outstanding")
    PortalOrderService.Outstanding outstanding(@Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String token) {
        return orders.outstanding(access.require(token));
    }

    private static List<PortalOrderService.AskLine> lines(List<LineRequest> lines) {
        return lines.stream().map(l -> new PortalOrderService.AskLine(l.itemId(), l.qty())).toList();
    }

    private ResponseEntity<PortalOrderService.Me> signedIn(PortalAccessService.SignedIn s) {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(s.token(), properties.sessionTtl()))
                .body(orders.me(access.require(s.token())));
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(properties.cookieSecure()).sameSite("Strict").path(PATH)
                .maxAge(maxAge).build().toString();
    }
}
