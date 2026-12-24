package com.setupsworks.marunthagam.modules.channels.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.channels.service.ShopService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The business's own order page. No Marunthagam account; the shop key and the order's own reference are all it takes. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/public/shop", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Order page", description = "OMN-02: a customer orders, follows and repeats an order.")
class ShopController {

    @Schema(name = "ShopLineRequest")
    record Line(@NotNull UUID itemId, @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("1000") BigDecimal qty) {
    }

    @Schema(name = "ShopOrderRequest")
    record Order(@NotNull UUID ref, @NotBlank @Size(max = 100) String name, @NotBlank @Pattern(regexp = "\\+?[0-9]{10,14}") String phone,
            @Size(max = 500) String address, @Size(max = 1000) String note, @NotEmpty @Size(max = 50) List<@Valid @NotNull Line> lines) {
    }

    private final ShopService shop;

    ShopController(ShopService shop) {
        this.shop = shop;
    }

    @Operation(operationId = "getShop", summary = "Whose order page this is")
    @GetMapping("/{key}")
    ShopService.Shop get(@PathVariable @Size(max = 40) String key) {
        return shop.shop(key);
    }

    @Operation(operationId = "searchShop", summary = "Find a medicine")
    @GetMapping("/{key}/items")
    List<ShopService.Product> items(@PathVariable @Size(max = 40) String key, @RequestParam @Size(min = 2, max = 60) String q) {
        return shop.search(key, q);
    }

    @Operation(operationId = "placeShopOrder", summary = "Place an order, with the prescription", description = "The same ref again returns the first order.")
    @PostMapping(path = "/{key}/orders", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ShopService.Tracked order(@PathVariable @Size(max = 40) String key, @Valid @RequestPart("order") Order order,
            @RequestPart(name = "prescription", required = false) MultipartFile prescription) throws IOException {
        return shop.order(key, new ShopService.NewOrder(order.ref(), order.name(), order.phone(), order.address(), order.note(),
                order.lines().stream().map(l -> new ShopService.Wanted(l.itemId(), l.qty())).toList()),
                prescription == null ? null : prescription.getBytes());
    }

    @Operation(operationId = "trackShopOrder", summary = "Follow an order")
    @GetMapping("/{key}/orders/{ref}")
    ShopService.Tracked track(@PathVariable @Size(max = 40) String key, @PathVariable UUID ref) {
        return shop.track(key, ref);
    }

    @Operation(operationId = "cancelShopOrder", summary = "Cancel an order the shop has not taken up")
    @PostMapping("/{key}/orders/{ref}/cancel")
    ShopService.Tracked cancel(@PathVariable @Size(max = 40) String key, @PathVariable UUID ref) {
        return shop.cancel(key, ref);
    }
}
