package com.setupsworks.marunthagam.modules.compliance.web;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.compliance.service.ControlledStockService;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Statutory registers")
@RestController
@RequestMapping("/api/v1/compliance/controlled-stock")
class ControlledStockController {

    private final ControlledStockService service;

    ControlledStockController(ControlledStockService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    ControlledStockService.Register getControlledStock(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String schedule) {
        return service.register(from, to, schedule);
    }

    @GetMapping(path = "/export", produces = "text/csv")
    ResponseEntity<byte[]> exportControlledStock(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String schedule) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"controlled-stock.csv\"")
                .contentType(MediaType.parseMediaType("text/csv")).body(service.export(from, to, schedule));
    }
}
