package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Duration;

import com.setupsworks.marunthagam.modules.platform.service.DisclosureService;

import io.swagger.v3.oas.annotations.Hidden;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /.well-known/security.txt} (RFC 9116, SEC-16): plain text, public, 404 until a contact and the public address
 * are configured. Nginx passes this one path to the API; the web build is static.
 */
@RestController
@RequestMapping("/.well-known/security.txt")
@Hidden
class SecurityTxtController {

    private final DisclosureService service;

    SecurityTxtController(DisclosureService service) {
        this.service = service;
    }

    @GetMapping(produces = "text/plain;charset=UTF-8")
    ResponseEntity<String> securityTxt() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(service.securityTxt());
    }
}
