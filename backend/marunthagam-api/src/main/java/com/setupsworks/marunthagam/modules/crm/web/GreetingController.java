package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.GreetingService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/greetings", produces = MediaType.APPLICATION_JSON_VALUE)
class GreetingController {

    private final GreetingService service;

    GreetingController(GreetingService service) {
        this.service = service;
    }

    @GetMapping
    GreetingService.Book getGreetings() {
        return service.book();
    }

    @PutMapping
    GreetingService.Book updateGreetingSettings(@Valid @RequestBody GreetingService.Update body) {
        return service.update(body);
    }

    @PostMapping("/occasions")
    GreetingService.Book saveOccasion(@Valid @RequestBody GreetingService.SaveOccasion body) {
        return service.saveOccasion(body);
    }

    @PostMapping("/festivals")
    GreetingService.Book saveFestival(@Valid @RequestBody GreetingService.SaveFestival body) {
        return service.saveFestival(body);
    }

    @PostMapping("/send")
    GreetingService.Book sendGreetings() {
        return service.send();
    }
}
