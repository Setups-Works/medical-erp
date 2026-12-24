package com.setupsworks.marunthagam.modules.tenancy.web;

import com.setupsworks.marunthagam.modules.tenancy.service.PracticeService;
import com.setupsworks.marunthagam.modules.tenancy.service.PracticeService.PracticeView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Practice mode (AUT-12, onboarding Practice step). Tenant from the token only. Reads need
 * {@code tenancy.practice.view}, writes {@code tenancy.practice.manage} (checked in the service). The commands take
 * no body: their guard is the session state (409), not a version.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/onboarding/practice", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Practice mode", description = "A practice company of its own with sample data, and the guided tour.")
class PracticeController {

    private final PracticeService practice;

    PracticeController(PracticeService practice) {
        this.practice = practice;
    }

    @Operation(summary = "Practice status, the latest session and the guided tour with its progress")
    @ApiResponse(responseCode = "200", description = "Status and tour")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PracticeView getPractice() {
        return practice.get();
    }

    @Operation(summary = "Start practice mode", description = "Makes a separate practice company with sample medicines, a "
            + "supplier and a customer. An earlier ended session stays as history.")
    @ApiResponse(responseCode = "201", description = "Started")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PRACTICE_ALREADY_ACTIVE, TENANCY_ALREADY_LIVE, PRACTICE_INSIDE")
    @PostMapping("/start")
    ResponseEntity<PracticeView> startPractice() {
        return ResponseEntity.status(HttpStatus.CREATED).body(practice.start());
    }

    @Operation(summary = "Mark a tour step done", description = "Marking a step that is already done changes nothing.")
    @ApiResponse(responseCode = "200", description = "Whole state after the change")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (not a step code shape)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRACTICE_STEP_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "PRACTICE_NOT_ACTIVE, PRACTICE_STEP_NOT_AVAILABLE, "
            + "PRACTICE_STEP_NOT_DONE (it ticks itself once the document is posted)")
    @PostMapping("/steps/{code}/complete")
    PracticeView completePracticeStep(@PathVariable @Pattern(regexp = "[A-Za-z0-9_]{1,30}") String code) {
        return practice.completeStep(code);
    }

    @Operation(summary = "End practice mode", description = "Closes the practice company and marks the Practice set-up step done.")
    @ApiResponse(responseCode = "200", description = "Whole state after the change")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PRACTICE_NOT_ACTIVE, PRACTICE_INSIDE")
    @PostMapping("/end")
    PracticeView endPractice() {
        return practice.end();
    }
}
