package com.setupsworks.marunthagam.modules.imports.api;

import java.util.List;
import java.util.UUID;

/**
 * The part of an import that belongs to the module owning the data. Declare one Spring bean per import type; the
 * Import centre finds it and does the rest (upload, reading the file, the dry run, review, approve, error download).
 *
 * <p>Rules for an implementation (VALIDATION_AND_BUSINESS_RULES.md): the checks are the same as the screen that adds
 * one record by hand, with the same messages; nothing is created or changed during {@link #validate}; unknown master
 * values (a manufacturer, a unit) are errors, never silently created; {@link #create} goes through the module's normal
 * create path so its audit entries and rules apply. The tenant is the signed-in one ({@code TenantContext}); neither
 * method checks permissions (the Import centre checked {@link #permission()} before the job started).
 */
public interface ImportHandler {

    /** Stable type code, lower snake case, used in the URL and stored on the job (for example {@code items}). */
    String type();

    /** What people call it, for the type list (for example {@code Medicines}). */
    String label();

    /** The permission needed to upload and approve this type (rule 13: a permission, never a role name). */
    String permission();

    /** The columns, in template order. */
    List<ImportColumn> columns();

    /** Values that must not repeat in one file; none by default. Called only for rows that have no other error. */
    default List<DuplicateKey> duplicateKeys(ImportRow row) {
        return List.of();
    }

    /**
     * A business setting (BOOLEAN key) that must be on before this type is offered, uploaded or re-run; null = always
     * available. For rules that are not confirmed yet and ship off by default (AGENTS.md rule 15 / section 9).
     */
    default String requiredSetting() {
        return null;
    }

    /** Whether this type can create missing masters when the person switches that on (CAT-29). */
    default boolean canCreateMasters() {
        return false;
    }

    /**
     * What creating this row would also create, when {@link ImportRow#createMissing()}; none by default. Called only for
     * rows without errors. {@link #create} then creates them, audited, in the commit transaction.
     */
    default List<NewMaster> newMasters(ImportRow row) {
        return List.of();
    }

    /**
     * Every problem with the row, all at once; empty when it can be created. Called in the dry run and again at
     * commit (so a record added meanwhile is caught). Must not write.
     */
    List<RowError> validate(ImportRow row);

    /**
     * Creates the record for a row that passed {@link #validate} a moment ago, in the commit transaction.
     *
     * @return the id of the new record
     * @throws ImportRowRejected when it can't be created after all
     */
    UUID create(ImportRow row);
}
