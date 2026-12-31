package com.setupsworks.marunthagam.modules.party.web;

import java.io.IOException;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.party.service.LicenceScanService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** A party licence's scan (PTY-19). Tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/parties/{partyId}/licences/{licenceId}/scan")
@Tag(name = "Party licences", description = "Scans of a supplier's or customer's licences.")
class LicenceScanController {

    private final LicenceScanService service;

    LicenceScanController(LicenceScanService service) {
        this.service = service;
    }

    @Operation(summary = "Upload or replace the scan (PDF, JPEG or PNG, at most 5 MB)")
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_LICENCE_NOT_FOUND (also another business's)")
    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission({ "party.supplier.create", "party.customer.create" })
    ResponseEntity<Void> uploadLicenceScan(@PathVariable UUID partyId, @PathVariable UUID licenceId,
            @RequestPart("file") MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "licence"
                : file.getOriginalFilename();
        service.upload(partyId, licenceId, name, file.getBytes());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Download the scan")
    @ApiResponse(responseCode = "200", description = "The file")
    @ApiResponse(responseCode = "404", description = "PARTY_LICENCE_NOT_FOUND, PARTY_LICENCE_SCAN_NOT_FOUND")
    @GetMapping(produces = { "application/pdf", "image/jpeg", "image/png" })
    @RequiresPermission({ "party.supplier.view", "party.customer.view" })
    ResponseEntity<byte[]> licenceScan(@PathVariable UUID partyId, @PathVariable UUID licenceId) {
        StoredFileContent file = service.open(partyId, licenceId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, file.info().kind().contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.info().originalName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }
}
