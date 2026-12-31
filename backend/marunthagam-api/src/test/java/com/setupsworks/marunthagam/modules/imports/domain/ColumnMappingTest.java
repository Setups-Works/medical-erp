package com.setupsworks.marunthagam.modules.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.domain.TabularReader.SheetRow;

import org.junit.jupiter.api.Test;

class ColumnMappingTest {

    private static final List<ImportColumn> COLUMNS = List.of(
            new ImportColumn("name", "Medicine name", true, "", ""),
            new ImportColumn("genericName", "Generic name", false, "", ""));

    @Test
    void matchesKeysAndLabelsIgnoringCaseSpacesAndPunctuation() {
        ColumnMapping m = ColumnMapping.of(COLUMNS, List.of("  MEDICINE NAME ", "generic_name", "Shelf", ""));

        assertThat(m.ignoredColumns()).containsExactly("Shelf");
        ImportRow row = m.row(new SheetRow(2, List.of("Syrup", "Paracetamol", "A1", "")));
        assertThat(row.rowNumber()).isEqualTo(2);
        assertThat(row.values()).containsEntry("name", "Syrup").containsEntry("genericName", "Paracetamol")
                .doesNotContainKey("Shelf");
    }

    @Test
    void aMissingOptionalColumnIsAnEmptyString() {
        ColumnMapping m = ColumnMapping.of(COLUMNS, List.of("name"));
        assertThat(m.row(new SheetRow(3, List.of("Syrup"))).values()).containsEntry("genericName", "");
        // A short row (fewer cells than the header) is also fine.
        assertThat(m.row(new SheetRow(4, List.of())).text("name")).isNull();
    }

    @Test
    void aMissingRequiredColumnIsRefusedWithItsLabel() {
        assertThatThrownBy(() -> ColumnMapping.of(COLUMNS, List.of("Generic name")))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("IMPORTS_COLUMNS_MISSING");
                    assertThat(e.getMessage()).contains("Medicine name");
                });
    }

    @Test
    void aColumnGivenTwiceIsRefused() {
        assertThatThrownBy(() -> ColumnMapping.of(COLUMNS, List.of("name", "Medicine name")))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("IMPORTS_COLUMN_DUPLICATED"));
    }

    @Test
    void anAliasMapsAnotherProgramsHeaderButOurOwnNamesWin() {
        java.util.Map<String, String> aliases = java.util.Map.of("Item Name", "name", "Salt", "genericName",
                "Medicine name", "genericName", "Shelf", "noSuchColumn");
        ColumnMapping m = ColumnMapping.of(COLUMNS, List.of("ITEM-NAME", "Salt", "Shelf"), aliases);

        assertThat(m.ignoredColumns()).containsExactly("Shelf");
        assertThat(m.row(new SheetRow(2, List.of("Syrup", "Paracetamol", "A1"))).values())
                .containsEntry("name", "Syrup").containsEntry("genericName", "Paracetamol");
        // "Medicine name" is the column's own label: the alias that points elsewhere does not steal it.
        assertThat(ColumnMapping.of(COLUMNS, List.of("Medicine name"), aliases).row(new SheetRow(2, List.of("X")))
                .values()).containsEntry("name", "X").containsEntry("genericName", "");
    }

    @Test
    void anAliasStillHonoursTheRequiredColumns() {
        assertThatThrownBy(() -> ColumnMapping.of(COLUMNS, List.of("Salt"), java.util.Map.of("Salt", "genericName")))
                .isInstanceOf(MarunthagamException.class);
    }
}
