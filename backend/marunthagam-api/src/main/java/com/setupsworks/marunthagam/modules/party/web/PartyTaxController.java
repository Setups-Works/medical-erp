package com.setupsworks.marunthagam.modules.party.web;

import java.io.IOException;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.party.service.PartyTaxService;
import com.setupsworks.marunthagam.modules.party.service.PartyTaxService.TaxInput;
import com.setupsworks.marunthagam.modules.party.service.PartyTaxService.TaxView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Income-tax and MSME details of one supplier or customer (PTY-22, PTY-23). Permissions in the service. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party tax details", description = "PAN, TDS, related party and MSME details.")
class PartyTaxController {

    @Schema(name = "PartyTaxRequest")
    record PartyTaxRequest(@Size(max = 10) String pan, boolean relatedParty, boolean tdsApplicable,
            @Size(max = 50) String tdsSection, @Size(max = 50) String msmeCategory, @Size(max = 30) String udyamNo,
            @Min(1) @Max(45) Integer msmeAgreementDays) {
    }

    private final PartyTaxService service;

    PartyTaxController(PartyTaxService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyTax", summary = "Income-tax and MSME details", description = "ETag = the party's version.")
    @ApiResponse(responseCode = "200", description = "The details and the choices")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also a doctor or another tenant's party)")
    @GetMapping("/tax")
    ResponseEntity<TaxView> getPartyTax(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(operationId = "setPartyTax", summary = "Set the income-tax and MSME details", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_PAN_INVALID, PARTY_PAN_GSTIN_MISMATCH, PARTY_TDS_SECTION_REQUIRED, PARTY_MSME_*, PARTY_UDYAM_INVALID")
    @PutMapping(path = "/tax", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TaxView> setPartyTax(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyTaxRequest r) {
        return tagged(service.set(id, new TaxInput(r.pan(), r.relatedParty(), r.tdsApplicable(), r.tdsSection(),
                r.msmeCategory(), r.udyamNo(), r.msmeAgreementDays()), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "uploadUdyamCertificate", summary = "Upload or replace the Udyam certificate (PDF, JPEG or PNG, at most 5 MB)")
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "422", description = "PARTY_UDYAM_REQUIRED")
    @PutMapping(path = "/udyam-certificate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Void> uploadUdyamCertificate(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "udyam-certificate" : file.getOriginalFilename();
        service.uploadCertificate(id, name, file.getBytes());
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "downloadUdyamCertificate", summary = "Download the Udyam certificate")
    @ApiResponse(responseCode = "200", description = "The file")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND, PARTY_UDYAM_CERTIFICATE_NOT_FOUND")
    @GetMapping(path = "/udyam-certificate", produces = { "application/pdf", "image/jpeg", "image/png" })
    ResponseEntity<byte[]> downloadUdyamCertificate(@PathVariable UUID id) {
        StoredFileContent file = service.openCertificate(id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, file.info().kind().contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.info().originalName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store").header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    @Operation(operationId = "removeUdyamCertificate", summary = "Remove the Udyam certificate")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND, PARTY_UDYAM_CERTIFICATE_NOT_FOUND")
    @DeleteMapping("/udyam-certificate")
    ResponseEntity<Void> removeUdyamCertificate(@PathVariable UUID id) {
        service.removeCertificate(id);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<TaxView> tagged(TaxView v) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }
}
