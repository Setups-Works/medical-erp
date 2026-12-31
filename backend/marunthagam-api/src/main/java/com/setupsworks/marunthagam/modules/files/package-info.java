/**
 * Uploaded files of a tenant: stores them behind {@code files::api} ({@code FileStore}) after checking, from the bytes,
 * that they are what the caller allows (CSV / XLSX today) and not too large. Used by the Import centre (PLT-16).
 */
@org.springframework.modulith.ApplicationModule(id = "files", allowedDependencies = { "audit::api" })
package com.setupsworks.marunthagam.modules.files;
