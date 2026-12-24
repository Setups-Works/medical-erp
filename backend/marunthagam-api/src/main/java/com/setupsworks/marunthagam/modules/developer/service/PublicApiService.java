package com.setupsworks.marunthagam.modules.developer.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * The description (OpenAPI) of the calls an API key can make, and of nothing else. {@code OpenApiExportTest} writes the file
 * from the running application and {@code api_scope_endpoint}, so it can't drift from the code.
 */
@Service
public class PublicApiService {

    private static final String FILE = "developer/public-api.json";

    private final PermissionChecker permissions;
    private final String document;

    PublicApiService(PermissionChecker permissions) {
        this.permissions = permissions;
        try {
            this.document = new ClassPathResource(FILE).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing " + FILE, e);
        }
    }

    public String document() {
        permissions.require(ApiKeyService.VIEW);
        return document;
    }
}
