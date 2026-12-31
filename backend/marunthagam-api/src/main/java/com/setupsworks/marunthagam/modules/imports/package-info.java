/**
 * Data import (PLT-16) and the Import centre (ADM-06): every import is a job (upload, check without writing, review,
 * approve, create). The module knows nothing about medicines, suppliers or customers: each owning module adds an
 * {@code imports.api.ImportHandler} for its type. Depends on {@code files::api} (the uploaded file) and
 * {@code audit::api}; the modules that offer a type depend on {@code imports::api}, never the other way round.
 */
@org.springframework.modulith.ApplicationModule(id = "imports", allowedDependencies = { "audit::api", "files::api", "platform::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.imports;
