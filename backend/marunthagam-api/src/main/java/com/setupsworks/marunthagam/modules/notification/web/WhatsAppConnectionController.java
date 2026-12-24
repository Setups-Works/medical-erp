package com.setupsworks.marunthagam.modules.notification.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.notification.service.WhatsAppCloudService;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Notifications")
@RestController
class WhatsAppConnectionController {

    private final WhatsAppCloudService service;

    WhatsAppConnectionController(WhatsAppCloudService service) {
        this.service = service;
    }

    @GetMapping(path = "/api/v1/whatsapp-connection", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppCloudService.Status getWhatsAppConnection() {
        return service.status();
    }

    @PutMapping(path = "/api/v1/whatsapp-connection", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppCloudService.Status connectWhatsApp(@Valid @RequestBody WhatsAppCloudService.Connect body) {
        return service.connect(body);
    }

    @PostMapping(path = "/api/v1/whatsapp-connection/test", produces = MediaType.APPLICATION_JSON_VALUE)
    WhatsAppCloudService.Status testWhatsAppConnection() {
        return service.test();
    }

    /** Called by Meta, not by the app, so it is not in the API description. */
    @Hidden
    @GetMapping(path = "/api/v1/public/whatsapp/{id}", produces = MediaType.TEXT_PLAIN_VALUE)
    ResponseEntity<String> verify(@PathVariable UUID id,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        return service.verify(id, token, challenge).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).build());
    }

    @Hidden
    @PostMapping("/api/v1/public/whatsapp/{id}")
    ResponseEntity<Void> receive(@PathVariable UUID id,
            @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature, @RequestBody byte[] body) {
        return ResponseEntity.status(service.receive(id, signature, body) ? HttpStatus.OK : HttpStatus.FORBIDDEN)
                .build();
    }
}
