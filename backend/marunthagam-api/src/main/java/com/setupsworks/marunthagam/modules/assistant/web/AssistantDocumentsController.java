package com.setupsworks.marunthagam.modules.assistant.web;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.assistant.service.DocumentService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** AIA-12: the documents the assistant may search. */
@RestController
@RequestMapping(path = "/api/v1/admin/assistant/documents", produces = MediaType.APPLICATION_JSON_VALUE)
class AssistantDocumentsController {

    record AssistantDocumentTitle(@NotBlank(message = "Give a title of 1 to 120 characters.") @Size(max = 120, message = "Give a title of 1 to 120 characters.") String title, @NotNull Long version) {
    }

    record AssistantDocumentSearchSwitch(@NotNull Boolean enabled) {
    }

    private final DocumentService documents;

    AssistantDocumentsController(DocumentService documents) {
        this.documents = documents;
    }

    @GetMapping
    DocumentService.Library library() {
        return documents.library();
    }

    @PutMapping("/search-setting")
    DocumentService.Library setSearch(@Valid @RequestBody AssistantDocumentSearchSwitch body) {
        return documents.setSearch(body.enabled());
    }

    @GetMapping("/search")
    List<DocumentService.Hit> search(@RequestParam String query) {
        return documents.search(query);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentService.Document add(@RequestPart("file") MultipartFile file, @RequestParam(required = false) String title) throws IOException {
        return documents.add(title, file.getOriginalFilename(), file.getBytes());
    }

    @PutMapping("/{id}")
    DocumentService.Document rename(@PathVariable UUID id, @Valid @RequestBody AssistantDocumentTitle body) {
        return documents.rename(id, body.title(), body.version());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) {
        documents.remove(id);
    }
}
