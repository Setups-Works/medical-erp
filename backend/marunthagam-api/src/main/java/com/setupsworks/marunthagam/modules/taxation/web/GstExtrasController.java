package com.setupsworks.marunthagam.modules.taxation.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.dto.request.CancelRcmRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.request.ImsActionRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.request.PostRcmRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.CompositionReturnsResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.Gstr9Response;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ImsRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.service.CompositionReturnService;
import com.setupsworks.marunthagam.modules.taxation.service.Gstr9Service;
import com.setupsworks.marunthagam.modules.taxation.service.ImsService;
import com.setupsworks.marunthagam.modules.taxation.service.RcmService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "GST")
@RestController
@RequestMapping("/api/v1/gst")
class GstExtrasController {

    private static final String VIEW = "taxation.report.view";
    private static final String MANAGE = "taxation.return.manage";

    private final RcmService rcm;
    private final ImsService ims;
    private final Gstr9Service gstr9;

    private final CompositionReturnService composition;

    GstExtrasController(RcmService rcm, ImsService ims, Gstr9Service gstr9, CompositionReturnService composition) {
        this.composition = composition;
        this.rcm = rcm;
        this.ims = ims;
        this.gstr9 = gstr9;
    }

    @GetMapping(path = "/rcm", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    RcmRegisterResponse getRcm(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return rcm.register(period, companyId);
    }

    @PostMapping(path = "/rcm", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    RcmRegisterResponse postRcm(@Valid @RequestBody PostRcmRequest body) {
        return rcm.post(body);
    }

    @PostMapping(path = "/rcm/{id}/cancel", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    RcmRegisterResponse cancelRcm(@PathVariable UUID id, @Valid @RequestBody CancelRcmRequest body) {
        return rcm.cancel(id, body);
    }

    @GetMapping(path = "/ims", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    ImsRegisterResponse getIms(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return ims.register(period, companyId);
    }

    @PutMapping(path = "/ims", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ImsRegisterResponse actOnIms(@RequestParam String period, @RequestParam(required = false) UUID companyId,
            @Valid @RequestBody ImsActionRequest body) {
        return ims.act(period, companyId, body);
    }

    @GetMapping(path = "/gstr9", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    Gstr9Response getGstr9(@RequestParam String year, @RequestParam(required = false) UUID companyId) {
        return gstr9.annual(year, companyId);
    }

    @GetMapping(path = "/gstr9/export", produces = "text/csv")
    @RequiresPermission(VIEW)
    ResponseEntity<byte[]> exportGstr9(@RequestParam String year, @RequestParam(required = false) UUID companyId) {
        var file = gstr9.export(year, companyId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }

    @GetMapping(path = "/composition", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    CompositionReturnsResponse getCompositionReturns(@RequestParam String year,
            @RequestParam(required = false) UUID companyId) {
        return composition.year(year, companyId);
    }

    @GetMapping(path = "/composition/export", produces = "text/csv")
    @RequiresPermission(VIEW)
    ResponseEntity<byte[]> exportCompositionReturn(@RequestParam String year,
            @RequestParam(required = false) UUID companyId, @RequestParam(required = false) Integer quarter) {
        var file = composition.export(year, companyId, quarter);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
