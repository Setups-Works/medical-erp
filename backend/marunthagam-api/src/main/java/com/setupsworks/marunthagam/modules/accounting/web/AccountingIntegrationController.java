package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.accounting.service.TallyExportService;
import com.setupsworks.marunthagam.modules.accounting.service.ZohoSyncService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Accounting")
@RestController
@RequestMapping("/api/v1/accounting/integrations")
class AccountingIntegrationController {

    private final TallyExportService tally;
    private final ZohoSyncService zoho;

    AccountingIntegrationController(TallyExportService tally, ZohoSyncService zoho) {
        this.tally = tally;
        this.zoho = zoho;
    }

    @GetMapping(path = "/tally/masters", produces = { "application/xml", MediaType.APPLICATION_JSON_VALUE })
    ResponseEntity<byte[]> exportTallyMasters() {
        return download(tally.masters());
    }

    @GetMapping(path = "/tally/vouchers", produces = { "application/xml", MediaType.APPLICATION_JSON_VALUE })
    ResponseEntity<byte[]> exportTallyVouchers(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return download(tally.vouchers(from, to));
    }

    @GetMapping(path = "/zoho", produces = MediaType.APPLICATION_JSON_VALUE)
    ZohoSyncService.Status getZohoStatus() {
        return zoho.status();
    }

    @PutMapping(path = "/zoho", produces = MediaType.APPLICATION_JSON_VALUE)
    ZohoSyncService.Status connectZoho(@Valid @RequestBody ZohoSyncService.Connect body) {
        return zoho.connect(body);
    }

    @PostMapping(path = "/zoho/sync", produces = MediaType.APPLICATION_JSON_VALUE)
    ZohoSyncService.Status syncZoho(@Valid @RequestBody ZohoSyncService.Period body) {
        return zoho.sync(body);
    }

    private static ResponseEntity<byte[]> download(TallyExportService.File file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.APPLICATION_XML).body(file.bytes());
    }
}
