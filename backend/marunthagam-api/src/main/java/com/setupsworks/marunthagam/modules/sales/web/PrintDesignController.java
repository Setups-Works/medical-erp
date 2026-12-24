package com.setupsworks.marunthagam.modules.sales.web;

import java.io.IOException;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.service.PrintDesignService;
import com.setupsworks.marunthagam.modules.sales.service.PrintDesignService.Logo;
import com.setupsworks.marunthagam.modules.sales.service.PrintDesignService.Options;
import com.setupsworks.marunthagam.modules.sales.service.PrintDesignService.SaveRequest;
import com.setupsworks.marunthagam.modules.sales.service.PrintDesignService.View;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Print designer (/admin/printing/designer, DOC-05). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/print-designs", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Print designer", description = "Choose the fields, logo, terms and copies of printed documents.")
class PrintDesignController {

    record LogoForm(@NotNull @Schema(description = "PNG or JPEG image") MultipartFile file) {
    }

    private final PrintDesignService service;

    PrintDesignController(PrintDesignService service) {
        this.service = service;
    }

    @Operation(operationId = "getPrintDesignOptions", summary = "Document types, their choosable fields and the limits", description = "Needs sales.printdesign.view.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "getPrintDesign", summary = "The design of a document type (the defaults when none is saved)", description = "Needs sales.printdesign.view. The ETag is the version.")
    @GetMapping("/{docType}")
    ResponseEntity<View> get(@PathVariable String docType) {
        View v = service.get(docType);
        return v.version() == null ? ResponseEntity.ok(v) : ResponseEntity.ok().eTag(Versions.etag(v.version())).body(v);
    }

    @Operation(operationId = "savePrintDesign", summary = "Save the design of a document type", description = "Needs sales.printdesign.manage. First save: no If-Match. Later saves: If-Match = version (409 when it moved on).")
    @PutMapping(path = "/{docType}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<View> save(@PathVariable String docType, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody SaveRequest request) {
        View v = service.save(docType, ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
        return ResponseEntity.ok().eTag(Versions.etag(v.version())).body(v);
    }

    @Operation(operationId = "resetPrintDesign", summary = "Go back to the standard design", description = "Needs sales.printdesign.manage. Deletes the saved design.")
    @DeleteMapping("/{docType}")
    View reset(@PathVariable String docType) {
        return service.reset(docType);
    }

    @Operation(operationId = "uploadPrintLogo", summary = "Set the logo (PNG or JPEG)", description = "Needs sales.printdesign.manage and a saved design. The kind is found from the bytes, not the name.")
    @PostMapping(path = "/{docType}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    View uploadLogo(@PathVariable String docType, @jakarta.validation.Valid @ModelAttribute LogoForm form) throws IOException {
        return service.uploadLogo(docType, form.file().getOriginalFilename(), form.file().getBytes());
    }

    @Operation(operationId = "removePrintLogo", summary = "Remove the logo")
    @DeleteMapping("/{docType}/logo")
    View removeLogo(@PathVariable String docType) {
        return service.removeLogo(docType);
    }

    @Operation(operationId = "getPrintLogo", summary = "The logo image", description = "Needs sales.printdesign.view or sales.invoice.print.")
    @ApiResponse(responseCode = "200", description = "The image", content = @Content(mediaType = "image/*", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/{docType}/logo", produces = MediaType.ALL_VALUE)
    ResponseEntity<byte[]> logo(@PathVariable String docType) {
        Logo l = service.logo(docType);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(l.contentType())).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(l.bytes());
    }
}
