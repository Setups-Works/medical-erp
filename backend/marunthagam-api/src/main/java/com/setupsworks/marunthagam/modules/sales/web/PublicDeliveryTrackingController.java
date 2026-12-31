package com.setupsworks.marunthagam.modules.sales.web;

import com.setupsworks.marunthagam.modules.sales.dto.request.RiderPositionRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryTrackingResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RiderSharingResponse;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryTrackingService;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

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

/** DLV-02: the customer's and the rider's pages. No account; the random token is the key. Rate-limited per IP. */
@Tag(name = "Order tracking")
@RestController
@SecurityRequirements
@RequestMapping(path = "/api/v1/public/delivery", produces = MediaType.APPLICATION_JSON_VALUE)
class PublicDeliveryTrackingController {

    private final DeliveryTrackingService service;

    PublicDeliveryTrackingController(DeliveryTrackingService service) {
        this.service = service;
    }

    @GetMapping("/tracking/{token}")
    DeliveryTrackingResponse trackDelivery(@PathVariable String token) {
        return service.track(token);
    }

    @GetMapping("/riders/{token}")
    RiderSharingResponse getRiderSharing(@PathVariable String token) {
        return service.sharing(token);
    }

    @PostMapping(path = "/riders/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    RiderSharingResponse shareRiderPosition(@PathVariable String token, @Valid @RequestBody RiderPositionRequest p) {
        return service.share(token, p);
    }

    @DeleteMapping("/riders/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stopRiderSharing(@PathVariable String token) {
        service.stop(token);
    }
}
