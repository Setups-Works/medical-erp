package com.setupsworks.marunthagam.modules.tenancy.web;

import java.io.IOException;

import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;
import com.setupsworks.marunthagam.modules.tenancy.service.OwnLicenceScanService;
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

/** The photo or PDF of one of the firm's own licences (AUT-07). Tenant from the token only. */
@RestController
@RequestMapping("/api/v1/onboarding/licences/{kind}/scan")
@Tag(name = "Onboarding")
class OwnLicenceScanController {

    private final OwnLicenceScanService service;

    OwnLicenceScanController(OwnLicenceScanService service) {
        this.service = service;
    }

    @Operation(summary = "Upload or replace the photo of one of your own licences (PDF, JPEG or PNG, at most 5 MB)")
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_LICENCE_NOT_FOUND (save the licence first)")
    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission("tenancy.onboarding.manage")
    ResponseEntity<Void> uploadOwnLicenceScan(@PathVariable Licence.Kind kind, @RequestPart("file") MultipartFile file)
            throws IOException {
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "licence"
                : file.getOriginalFilename();
        service.upload(kind, name, file.getBytes());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Download the photo of one of your own licences")
    @ApiResponse(responseCode = "200", description = "The file")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_LICENCE_NOT_FOUND, TENANCY_LICENCE_SCAN_NOT_FOUND")
    @GetMapping(produces = { "application/pdf", "image/jpeg", "image/png" })
    @RequiresPermission("tenancy.onboarding.view")
    ResponseEntity<byte[]> ownLicenceScan(@PathVariable Licence.Kind kind) {
        StoredFileContent file = service.open(kind);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, file.info().kind().contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.info().originalName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }
}
