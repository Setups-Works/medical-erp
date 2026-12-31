package com.setupsworks.marunthagam.modules.taxation.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.dto.request.GstFilingRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.request.Gstr2bImportRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.request.ItcBlockRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.GstFileContent;
import com.setupsworks.marunthagam.modules.taxation.dto.response.GstSummaryResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.Gstr1Response;
import com.setupsworks.marunthagam.modules.taxation.dto.response.Gstr3bResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ItcRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ReconciliationResponse;
import com.setupsworks.marunthagam.modules.taxation.service.GstReturnService;
import com.setupsworks.marunthagam.modules.taxation.service.Gstr2bService;
import com.setupsworks.marunthagam.modules.taxation.service.ItcService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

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

@Tag(name = "GST")
@RestController
@RequestMapping("/api/v1/gst/returns")
class GstReturnController {

    private static final String VIEW = "taxation.report.view";
    private static final String MANAGE = "taxation.return.manage";

    private final GstReturnService returns;
    private final ItcService itc;
    private final Gstr2bService gstr2b;

    GstReturnController(GstReturnService returns, ItcService itc, Gstr2bService gstr2b) {
        this.returns = returns;
        this.itc = itc;
        this.gstr2b = gstr2b;
    }

    @GetMapping(path = "/summary", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    GstSummaryResponse getGstSummary(@RequestParam String period,
            @RequestParam(required = false) UUID companyId) {
        return returns.summary(period, companyId);
    }

    @PostMapping(path = "/filings", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    GstSummaryResponse recordGstFiling(@Valid @RequestBody GstFilingRequest body) {
        return returns.recordFiling(body);
    }

    @GetMapping(path = "/gstr1", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    Gstr1Response getGstr1(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return returns.gstr1(period, companyId);
    }

    @GetMapping(path = "/gstr1/export", produces = { "application/json", "text/csv" })
    @RequiresPermission(VIEW)
    ResponseEntity<byte[]> exportGstr1(@RequestParam String period, @RequestParam(required = false) UUID companyId,
            @RequestParam(defaultValue = "json") String format) {
        return download(returns.exportGstr1(period, companyId, format));
    }

    @GetMapping(path = "/gstr3b", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    Gstr3bResponse getGstr3b(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return returns.gstr3b(period, companyId);
    }

    @GetMapping(path = "/gstr3b/export", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    ResponseEntity<byte[]> exportGstr3b(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return download(returns.exportGstr3b(period, companyId));
    }

    @GetMapping(path = "/itc", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    ItcRegisterResponse getItcRegister(@RequestParam String period, @RequestParam(required = false) UUID companyId) {
        return itc.register(period, companyId);
    }

    @PutMapping(path = "/itc", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ItcRegisterResponse setItcEligibility(@RequestParam String period,
            @RequestParam(required = false) UUID companyId, @Valid @RequestBody ItcBlockRequest body) {
        return itc.block(period, companyId, body);
    }

    @GetMapping(path = "/reconciliation", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(VIEW)
    ReconciliationResponse getReconciliation(@RequestParam String period,
            @RequestParam(required = false) UUID companyId) {
        return gstr2b.reconcile(period, companyId);
    }

    @PostMapping(path = "/reconciliation", produces = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ReconciliationResponse importGstr2b(@RequestParam String period, @RequestParam(required = false) UUID companyId,
            @Valid @RequestBody Gstr2bImportRequest body) {
        return gstr2b.importLines(period, companyId, body);
    }

    private static ResponseEntity<byte[]> download(GstFileContent file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
