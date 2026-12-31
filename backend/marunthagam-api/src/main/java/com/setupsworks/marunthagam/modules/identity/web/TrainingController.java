package com.setupsworks.marunthagam.modules.identity.web;

import java.util.List;

import com.setupsworks.marunthagam.modules.identity.service.TrainingService;
import com.setupsworks.marunthagam.modules.identity.service.TrainingService.AttemptResult;
import com.setupsworks.marunthagam.modules.identity.service.TrainingService.CertificateView;
import com.setupsworks.marunthagam.modules.identity.service.TrainingService.MyTraining;
import com.setupsworks.marunthagam.modules.identity.service.TrainingService.StaffPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Staff training (ADM-13). Lessons, quizzes and the certificate need a sign-in only; staff progress needs identity.user.view. */
@RestController
@RequestMapping(path = "/api/v1/training", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Staff training", description = "Lessons and quizzes per permission, and completion certificates.")
class TrainingController {

    @Schema(name = "TrainingAttemptRequest")
    record AttemptRequest(@NotNull(message = "Reload the lesson.") @Min(1) Integer version,
            @NotEmpty(message = "Answer every question.") @Size(max = 50) List<@NotNull(message = "Answer every question.") Integer> answers) {
    }

    private final TrainingService service;

    TrainingController(TrainingService service) {
        this.service = service;
    }

    @Operation(operationId = "getMyTraining", summary = "My lessons, how far I am and my certificate")
    @GetMapping
    MyTraining mine() {
        return service.mine();
    }

    @Operation(operationId = "answerTrainingQuiz", summary = "Hand in the answers of one quiz (option numbers, from 1)")
    @ApiResponse(responseCode = "200", description = "Marked")
    @ApiResponse(responseCode = "400", description = "IDENTITY_LESSON_ANSWERS_INVALID")
    @ApiResponse(responseCode = "404", description = "IDENTITY_LESSON_NOT_FOUND: no such lesson, or not one of mine")
    @ApiResponse(responseCode = "409", description = "IDENTITY_LESSON_CHANGED")
    @PostMapping(path = "/lessons/{code}/attempts", consumes = MediaType.APPLICATION_JSON_VALUE)
    AttemptResult answer(@PathVariable String code, @Valid @RequestBody AttemptRequest r) {
        return service.attempt(code, r.version(), r.answers());
    }

    @Operation(operationId = "issueTrainingCertificate", summary = "Get my certificate once every lesson is passed")
    @ApiResponse(responseCode = "200", description = "The new certificate, or the one I already have")
    @ApiResponse(responseCode = "409", description = "IDENTITY_TRAINING_NOT_FINISHED")
    @PostMapping("/certificate")
    CertificateView certificate() {
        return service.issue();
    }

    @Operation(operationId = "listTrainingStaff", summary = "How far each active person is")
    @GetMapping("/staff")
    StaffPage staff(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.staff(q, page, size);
    }
}
