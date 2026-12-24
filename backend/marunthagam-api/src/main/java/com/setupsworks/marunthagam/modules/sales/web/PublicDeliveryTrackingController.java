package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.sales.service.DeliveryTrackingService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/** DLV-02: the customer's and the rider's pages. No account; the random token is the key. Rate-limited per IP. */
@Tag(name = "Order tracking")
@RestController
@SecurityRequirements
@RequestMapping(path = "/api/v1/public/delivery", produces = MediaType.APPLICATION_JSON_VALUE)
class PublicDeliveryTrackingController {

    @Schema(name = "RiderPosition")
    record Position(@NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {
    }

    private final DeliveryTrackingService service;

    PublicDeliveryTrackingController(DeliveryTrackingService service) {
        this.service = service;
    }

    @GetMapping("/tracking/{token}")
    DeliveryTrackingService.Tracking trackDelivery(@PathVariable String token) {
        return service.track(token);
    }

    @GetMapping("/riders/{token}")
    DeliveryTrackingService.Sharing getRiderSharing(@PathVariable String token) {
        return service.sharing(token);
    }

    @PostMapping(path = "/riders/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    DeliveryTrackingService.Sharing shareRiderPosition(@PathVariable String token, @Valid @RequestBody Position p) {
        return service.share(token, p.latitude(), p.longitude());
    }

    @DeleteMapping("/riders/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stopRiderSharing(@PathVariable String token) {
        service.stop(token);
    }
}
