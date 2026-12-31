package com.setupsworks.marunthagam.modules.notification.web;

import java.util.UUID;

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
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.notification.service.WhatsAppLinkedDeviceService;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Notifications")
@RestController
class WhatsAppLinkedDeviceController {

    private final WhatsAppLinkedDeviceService service;

    WhatsAppLinkedDeviceController(WhatsAppLinkedDeviceService service) {
        this.service = service;
    }

    @GetMapping(path = "/api/v1/whatsapp-linked-device", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppLinkedDeviceService.View getWhatsAppLinkedDevice() {
        return service.view();
    }

    @PutMapping(path = "/api/v1/whatsapp-provider", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppLinkedDeviceService.View chooseWhatsAppProvider(@Valid @RequestBody WhatsAppLinkedDeviceService.ProviderRequest body) {
        return service.choose(body);
    }

    @PostMapping(path = "/api/v1/whatsapp-linked-device", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppLinkedDeviceService.View linkWhatsAppDevice(@Valid @RequestBody WhatsAppLinkedDeviceService.LinkRequest body) {
        return service.link(body);
    }

    @DeleteMapping(path = "/api/v1/whatsapp-linked-device", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppLinkedDeviceService.View unlinkWhatsAppDevice() {
        return service.unlink();
    }

    /** Called by the whatsapp-gateway, not by the app, so it is not in the API description. */
    @Hidden
    @PostMapping("/api/v1/public/whatsapp-gateway/{id}")
    ResponseEntity<Void> gatewayReport(@PathVariable UUID id,
            @RequestHeader(name = "X-Meno-Timestamp", required = false) String timestamp,
            @RequestHeader(name = "X-Meno-Signature", required = false) String signature, @RequestBody byte[] body) {
        return ResponseEntity.status(service.receive(id, timestamp, signature, body) ? HttpStatus.OK : HttpStatus.FORBIDDEN).build();
    }
}
