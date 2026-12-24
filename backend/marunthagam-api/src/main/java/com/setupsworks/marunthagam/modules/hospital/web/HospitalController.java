package com.setupsworks.marunthagam.modules.hospital.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.IndentLine;
import com.setupsworks.marunthagam.modules.hospital.service.AdmissionService;
import com.setupsworks.marunthagam.modules.hospital.service.AdmissionService.AdmissionPage;
import com.setupsworks.marunthagam.modules.hospital.service.AdmissionService.AdmissionView;
import com.setupsworks.marunthagam.modules.hospital.service.AdmissionService.Detail;
import com.setupsworks.marunthagam.modules.hospital.service.AdmissionService.Statement;
import com.setupsworks.marunthagam.modules.hospital.service.ClaimService;
import com.setupsworks.marunthagam.modules.hospital.service.ClaimService.ClaimView;
import com.setupsworks.marunthagam.modules.hospital.service.ClaimService.Claims;
import com.setupsworks.marunthagam.modules.hospital.service.PayerService;
import com.setupsworks.marunthagam.modules.hospital.service.PayerService.PayerView;
import com.setupsworks.marunthagam.modules.hospital.service.PayerService.Payers;
import com.setupsworks.marunthagam.security.JwtTokenService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The hospital pharmacy (INT-09, INT-13, INT-14). A hospital system calls the admission, indent and statement endpoints with an API key. */
@RestController
@RequestMapping(path = "/api/v1/hospital", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Hospital pharmacy", description = "Admissions, ward indents, IP bills, payers and claims.")
class HospitalController {

    private static final String NO_CONTROL = "^[^\\p{Cntrl}]*$";

    @Schema(name = "HospitalPayerRequest")
    record PayerRequest(@NotBlank(message = "Enter the payer's name.") @Size(max = 120) @Pattern(regexp = NO_CONTROL) String name,
            @NotBlank(message = "Choose a kind of payer.") @Size(max = 30) String type,
            @NotNull(message = "Enter the co-pay, 0 if none.") @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal copayPct,
            boolean active) {

        PayerService.PayerInput input() {
            return new PayerService.PayerInput(name, type, copayPct, active);
        }
    }

    @Schema(name = "HospitalPatient")
    record PatientRequest(@NotBlank(message = "Enter the patient's name.") @Size(max = 120) @Pattern(regexp = NO_CONTROL) String name,
            @Min(0) @Max(130) Integer age, @Size(max = 20) @Pattern(regexp = NO_CONTROL) String gender,
            @Pattern(regexp = "^$|^\\+?[0-9 -]{8,18}$", message = "Enter a phone number.") String mobile) {
    }

    @Schema(name = "HospitalAdmissionRequest")
    record AdmissionRequest(@NotNull(message = "Choose a branch.") UUID branchId,
            @NotBlank(message = "Enter the IP number.") @Size(max = 40) @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9/._-]*$", message = "Use letters, digits and / . _ -") String ipNo,
            @NotNull @Valid PatientRequest patient,
            @NotBlank(message = "Enter the ward.") @Size(max = 60) @Pattern(regexp = NO_CONTROL) String ward,
            @Size(max = 20) @Pattern(regexp = NO_CONTROL) String bed, @Size(max = 120) @Pattern(regexp = NO_CONTROL) String doctorName,
            UUID payerId, @Size(max = 60) @Pattern(regexp = NO_CONTROL) String payerRef,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal copayPct, LocalDate admittedOn) {
    }

    @Schema(name = "HospitalIndentLineRequest")
    record LineRequest(UUID itemId, @NotBlank(message = "Name the medicine.") @Size(max = 200) @Pattern(regexp = NO_CONTROL) String itemName,
            @NotNull(message = "Enter the quantity.") @DecimalMin(value = "0", inclusive = false, message = "Enter a quantity above 0.") @Digits(integer = 8, fraction = 3) BigDecimal qty) {
    }

    @Schema(name = "HospitalIndentRequest")
    record IndentRequest(@NotBlank(message = "Enter the indent number.") @Size(max = 40) @Pattern(regexp = NO_CONTROL) String refNo,
            @Size(max = 300) @Pattern(regexp = NO_CONTROL) String note,
            @NotEmpty(message = "Add at least one medicine.") @Size(max = 100) List<@NotNull @Valid LineRequest> lines) {
    }

    @Schema(name = "HospitalIndentCloseRequest")
    record IndentCloseRequest(@NotNull @Pattern(regexp = "ISSUED|CANCELLED") String status) {
    }

    @Schema(name = "HospitalBillRequest")
    record BillRequest(@NotBlank(message = "Enter the bill number.") @Size(max = 40) String billNo, UUID indentId) {
    }

    @Schema(name = "HospitalDischargeRequest")
    record DischargeRequest(LocalDate dischargedOn) {
    }

    @Schema(name = "HospitalClaimRequest")
    record ClaimRequest(@NotNull @Pattern(regexp = "SUBMITTED|APPROVED|REJECTED|SETTLED") String status, @Size(max = 60) @Pattern(regexp = NO_CONTROL) String claimRef,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal approved, @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal settled,
            @Size(max = 300) @Pattern(regexp = NO_CONTROL) String note) {
    }

    private final PayerService payers;
    private final AdmissionService admissions;
    private final ClaimService claims;

    HospitalController(PayerService payers, AdmissionService admissions, ClaimService claims) {
        this.payers = payers;
        this.admissions = admissions;
        this.claims = claims;
    }

    @Operation(operationId = "listHospitalPayers", summary = "Insurers, TPAs and companies who pay IP bills")
    @GetMapping("/payers")
    Payers payers() {
        return payers.list();
    }

    @Operation(operationId = "createHospitalPayer", summary = "Add a payer")
    @PostMapping("/payers")
    @ResponseStatus(HttpStatus.CREATED)
    PayerView createPayer(@Valid @RequestBody PayerRequest body) {
        return payers.create(body.input());
    }

    @Operation(operationId = "updateHospitalPayer", summary = "Change a payer")
    @PutMapping("/payers/{id}")
    PayerView updatePayer(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @Valid @RequestBody PayerRequest body) {
        return payers.update(id, body.input(), Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "listAdmissions", summary = "Admissions, newest first")
    @GetMapping("/admissions")
    AdmissionPage admissions(@RequestParam(required = false) @Pattern(regexp = "ADMITTED|DISCHARGED|CANCELLED") String status,
            @RequestParam(required = false) @Size(max = 40) String ipNo, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return admissions.list(status, ipNo, page, size);
    }

    @Operation(operationId = "admitPatient", summary = "Admit a patient; the same IP number again returns the admission")
    @PostMapping("/admissions")
    @ResponseStatus(HttpStatus.CREATED)
    AdmissionView admit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AdmissionRequest b) {
        var p = b.patient();
        return admissions.admit(new AdmissionService.AdmissionInput(b.branchId(), b.ipNo(), new AdmissionService.Patient(p.name().strip(), p.age(), p.gender(), p.mobile()),
                b.ward(), b.bed(), b.doctorName(), b.payerId(), b.payerRef(), b.copayPct(), b.admittedOn()), JwtTokenService.isApiClient(jwt));
    }

    @Operation(operationId = "getAdmission", summary = "One admission with its indents and IP bill")
    @GetMapping("/admissions/{id}")
    Detail admission(@PathVariable UUID id) {
        return admissions.detail(id);
    }

    @Operation(operationId = "getIpStatement", summary = "The consolidated pharmacy bill of an admission")
    @GetMapping("/admissions/{id}/statement")
    Statement statement(@PathVariable UUID id) {
        return admissions.statement(id);
    }

    @Operation(operationId = "raiseIndent", summary = "Raise a ward indent; the same number again changes nothing")
    @PostMapping("/admissions/{id}/indents")
    @ResponseStatus(HttpStatus.CREATED)
    Detail indent(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody IndentRequest b) {
        return admissions.raiseIndent(id, new AdmissionService.IndentInput(b.refNo().strip(), b.note(),
                b.lines().stream().map(l -> new IndentLine(null, l.itemId(), l.itemName().strip(), l.qty())).toList()), JwtTokenService.isApiClient(jwt));
    }

    @Operation(operationId = "closeIndent", summary = "Close or cancel a ward indent")
    @PostMapping("/indents/{id}/close")
    Detail closeIndent(@PathVariable UUID id, @Valid @RequestBody IndentCloseRequest b) {
        return admissions.closeIndent(id, b.status());
    }

    @Operation(operationId = "addAdmissionBill", summary = "Put a posted bill on an admission")
    @PostMapping("/admissions/{id}/bills")
    Detail addBill(@PathVariable UUID id, @Valid @RequestBody BillRequest b) {
        return admissions.addBill(id, b.billNo(), b.indentId());
    }

    @Operation(operationId = "dischargeAdmission", summary = "Discharge and freeze the IP bill")
    @PostMapping("/admissions/{id}/discharge")
    Detail discharge(@PathVariable UUID id, @Valid @RequestBody DischargeRequest b) {
        return admissions.discharge(id, b.dischargedOn());
    }

    @Operation(operationId = "cancelAdmission", summary = "Cancel an admission that has no bills")
    @PostMapping("/admissions/{id}/cancel")
    Detail cancel(@PathVariable UUID id) {
        return admissions.cancel(id);
    }

    @Operation(operationId = "listHospitalClaims", summary = "Claims on payers")
    @GetMapping("/claims")
    Claims claims(@RequestParam(required = false) @Pattern(regexp = "DRAFT|SUBMITTED|APPROVED|REJECTED|SETTLED") String status) {
        return claims.list(status);
    }

    @Operation(operationId = "startHospitalClaim", summary = "Start the claim of a discharged admission")
    @PostMapping("/admissions/{id}/claim")
    @ResponseStatus(HttpStatus.CREATED)
    ClaimView startClaim(@PathVariable UUID id) {
        return claims.start(id);
    }

    @Operation(operationId = "changeHospitalClaim", summary = "Move a claim to its next status")
    @PutMapping("/claims/{id}")
    ClaimView changeClaim(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @Valid @RequestBody ClaimRequest b) {
        return claims.change(id, new ClaimService.ClaimChange(b.status(), b.claimRef(), b.approved(), b.settled(), b.note()), Versions.fromIfMatch(ifMatch));
    }
}
