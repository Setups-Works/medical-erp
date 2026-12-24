package com.setupsworks.marunthagam.modules.taxation.web;

import java.util.UUID;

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

import com.setupsworks.marunthagam.modules.taxation.service.GstReturnService;
import com.setupsworks.marunthagam.modules.taxation.service.Gstr2bService;
import com.setupsworks.marunthagam.modules.taxation.service.ItcService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "GST")
@RestController
@RequestMapping("/api/v1/gst/returns")
class GstReturnController {

    private final GstReturnService returns;
    private final ItcService itc;
    private final Gstr2bService gstr2b;

    GstReturnController(GstReturnService returns, ItcService itc, Gstr2bService gstr2b) {
        this.returns = returns;
        this.itc = itc;
        this.gstr2b = gstr2b;
    }

    @GetMapping(path = "/summary", produces = MediaType.APPLICATION_JSON_VALUE)
    GstReturnService.Summary getGstSummary(@RequestParam String period,
            @RequestParam(required = false) UUID companyId) {
        return returns.summary(period, companyId);
    }

    @PostMapping(path = "/filings", produces = MediaType.APPLICATION_JSON_VALUE)
    GstReturnService.Summary recordGstFiling(@Valid @RequestBody GstReturnService.Filing body) {
        return returns.recordFiling(body);
    }

    @GetMapping(path = "/gstr1", produces = MediaType.APPLICATION_JSON_VALUE)
    GstReturnService.Gstr1 getGstr1(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return returns.gstr1(period, companyId);
    }

    @GetMapping(path = "/gstr1/export", produces = { "application/json", "text/csv" })
    ResponseEntity<byte[]> exportGstr1(@RequestParam String period, @RequestParam(required = false) UUID companyId,
            @RequestParam(defaultValue = "json") String format) {
        return download(returns.exportGstr1(period, companyId, format));
    }

    @GetMapping(path = "/gstr3b", produces = MediaType.APPLICATION_JSON_VALUE)
    GstReturnService.Gstr3b getGstr3b(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return returns.gstr3b(period, companyId);
    }

    @GetMapping(path = "/gstr3b/export", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<byte[]> exportGstr3b(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return download(returns.exportGstr3b(period, companyId));
    }

    @GetMapping(path = "/itc", produces = MediaType.APPLICATION_JSON_VALUE)
    ItcService.Register getItcRegister(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return itc.register(period, companyId);
    }

    @PutMapping(path = "/itc", produces = MediaType.APPLICATION_JSON_VALUE)
    ItcService.Register setItcEligibility(@RequestParam String period,
            @RequestParam(required = false) UUID companyId, @Valid @RequestBody ItcService.Block body) {
        return itc.block(period, companyId, body);
    }

    @GetMapping(path = "/reconciliation", produces = MediaType.APPLICATION_JSON_VALUE)
    Gstr2bService.Result getReconciliation(@RequestParam String period,
            @RequestParam(required = false) UUID companyId) {
        return gstr2b.reconcile(period, companyId);
    }

    @PostMapping(path = "/reconciliation", produces = MediaType.APPLICATION_JSON_VALUE)
    Gstr2bService.Result importGstr2b(@RequestParam String period, @RequestParam(required = false) UUID companyId,
            @Valid @RequestBody Gstr2bService.Import body) {
        return gstr2b.importLines(period, companyId, body);
    }

    private static ResponseEntity<byte[]> download(GstReturnService.File file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
