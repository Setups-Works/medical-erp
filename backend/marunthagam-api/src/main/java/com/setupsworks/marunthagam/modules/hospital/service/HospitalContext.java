package com.setupsworks.marunthagam.modules.hospital.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Secret;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.security.TenantContext;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Who is asking, which branches they may use, and sealing of patient details. */
@Component
class HospitalContext {

    private final HospitalStore store;
    private final BranchAccess access;
    private final SensitiveFieldCipher cipher;
    private final JsonMapper json;

    HospitalContext(HospitalStore store, BranchAccess access, SensitiveFieldCipher cipher, JsonMapper json) {
        this.store = store;
        this.access = access;
        this.cipher = cipher;
        this.json = json;
    }

    UUID tenant() {
        return TenantContext.requireTenantId();
    }

    UUID me() {
        return TenantContext.userId().orElse(null);
    }

    List<UUID> branches() {
        return List.copyOf(access.usable(tenant(), me(), store.branchIds(tenant())));
    }

    SensitiveFieldCipher.Sealed seal(UUID recordId, Object value) {
        if (!cipher.ready()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "HOSPITAL_VAULT_NOT_READY", "Patient details can't be stored until the server's encryption key is set up.");
        }
        return cipher.seal(tenant(), recordId, json.writeValueAsString(value));
    }

    <T> T open(UUID recordId, Secret s, Class<T> type) {
        return json.readValue(cipher.open(tenant(), recordId, s.cipher(), s.nonce(), s.wrappedKey(), s.keyId()), type);
    }

    String write(Object value) {
        return json.writeValueAsString(value);
    }

    <T> T read(String text, Class<T> type) {
        return json.readValue(text, type);
    }

    static MarunthagamException notFound(String what) {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "HOSPITAL_NOT_FOUND", "That " + what + " wasn't found.");
    }

    static MarunthagamException rule(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_CONTENT, code, message);
    }

    static MarunthagamException changed() {
        return new MarunthagamException(HttpStatus.CONFLICT, "HOSPITAL_CHANGED", "Someone else changed this. Load it again.");
    }

    static String trim(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
