package com.setupsworks.marunthagam.modules.compliance.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.compliance.dto.response.ComplianceActivityListResponse;
import com.setupsworks.marunthagam.modules.compliance.service.RegulatoryAuditService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Compliance")
@RestController
@RequestMapping("/api/v1/compliance/audit")
@RequiresPermission("compliance.audit.view")
class RegulatoryAuditController {

    private final RegulatoryAuditService service;

    RegulatoryAuditController(RegulatoryAuditService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    ComplianceActivityListResponse getComplianceActivity(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.activity(from, to);
    }

    @GetMapping(path = "/pack", produces = { "application/zip", MediaType.APPLICATION_JSON_VALUE })
    ResponseEntity<byte[]> downloadInspectionPack(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var pack = service.pack(from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + pack.filename() + "\"")
                .contentType(MediaType.parseMediaType("application/zip")).body(pack.bytes());
    }
}
