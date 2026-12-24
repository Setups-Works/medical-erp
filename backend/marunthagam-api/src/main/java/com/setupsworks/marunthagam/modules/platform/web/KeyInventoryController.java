package com.setupsworks.marunthagam.modules.platform.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.platform.service.KeyInventoryService;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Keys and secrets", description = "Marunthagam staff only.")
@RestController
@RequestMapping(path = "/api/v1/platform/keys", produces = MediaType.APPLICATION_JSON_VALUE)
class KeyInventoryController {

    private final KeyInventoryService service;

    KeyInventoryController(KeyInventoryService service) {
        this.service = service;
    }

    @GetMapping
    KeyInventoryService.Inventory getKeyInventory() {
        return service.inventory();
    }
}
