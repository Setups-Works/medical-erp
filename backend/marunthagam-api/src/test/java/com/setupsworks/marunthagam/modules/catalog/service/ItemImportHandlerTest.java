package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;

/** The medicine import's row rules without a database: the same messages as the form, never a silent master. */
class ItemImportHandlerTest {

    private static final UUID TENANT = UUID.randomUUID();

    private final ItemStore store = mock(ItemStore.class);
    private final ItemQueries queries = mock(ItemQueries.class);
    private final ItemCreateService creator = mock(ItemCreateService.class);
    private final ItemImportHandler handler = new ItemImportHandler(store, queries, creator,
            Validation.buildDefaultValidatorFactory().getValidator(), mock(com.setupsworks.marunthagam.modules.audit.api.AuditRecorder.class),
                java.time.Clock.systemUTC());

    private static ImportRow row(String... pairs) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put(pairs[i], pairs[i + 1]);
        }
        return new ImportRow(2, values);
    }

    private List<RowError> validate(ImportRow row) {
        when(queries.schedules()).thenReturn(List.<String[]>of(new String[] { "OTC", "OTC" }, new String[] { "H", "H" }));
        return TenantContext.callAs(TENANT, null, () -> handler.validate(row));
    }

    @Test
    void describesItselfFromTheMedicineFormsRules() {
        assertThat(handler.type()).isEqualTo("items");
        assertThat(handler.permission()).isEqualTo("catalog.item.manage");
        assertThat(handler.columns()).filteredOn(ImportColumn::required).extracting(ImportColumn::key).containsExactly("name");
        assertThat(handler.columns()).extracting(ImportColumn::key).doesNotHaveDuplicates();
    }

    @Test
    void aMinimalRowIsValid() {
        assertThat(validate(row("name", "Paracetamol 500 mg"))).isEmpty();
    }

    @Test
    void everyProblemComesBackAtOnceWithTheFormsMessages() {
        List<RowError> errors = validate(row("name", "", "code", "bad code!", "hsnCode", "123", "packQuantity", "1.2345",
                "schedule", "Z", "rxRequired", "perhaps"));

        assertThat(errors).extracting(e -> e.field() + ":" + e.code()).containsExactlyInAnyOrder(
                "name:NOT_BLANK", "code:PATTERN", "hsnCode:PATTERN", "packQuantity:PATTERN",
                "schedule:CATALOG_SCHEDULE_UNKNOWN", "rxRequired:CATALOG_RX_REQUIRED_INVALID");
        assertThat(errors).extracting(RowError::message).contains("Use letters, digits, / _ or - only.",
                "HSN codes have 4, 6 or 8 digits.", "Enter a number like 10 or 2.5.", "Choose a schedule from the list.");
    }

    @Test
    void textLongerThanTheTableAllowsIsRefused() {
        List<RowError> errors = validate(row("name", "x".repeat(201), "brand", "y".repeat(121)));
        assertThat(errors).extracting(RowError::field).containsExactlyInAnyOrder("name", "brand");
        assertThat(errors).extracting(RowError::code).containsOnly("SIZE");
    }

    @Test
    void anUnknownOrInactiveManufacturerRejectsTheRowAndNeverAddsOne() {
        when(store.manufacturerByName(TENANT, "Nobody Ltd")).thenReturn(Optional.empty());
        when(store.manufacturerByName(TENANT, "Sleepy")).thenReturn(Optional.of(new ItemStore.ManufacturerRef(UUID.randomUUID(), "Sleepy", false)));

        assertThat(validate(row("name", "A", "manufacturerName", "Nobody Ltd"))).extracting(RowError::code)
                .containsExactly("CATALOG_MANUFACTURER_UNKNOWN");
        assertThat(validate(row("name", "A", "manufacturerName", "Sleepy"))).extracting(RowError::code)
                .containsExactly("CATALOG_MANUFACTURER_INACTIVE");
        verify(store, org.mockito.Mockito.never()).findOrAddManufacturer(any(), anyString(), any(), any());
    }

    @Test
    void aZeroPackQuantityIsRefusedLikeTheForm() {
        assertThat(validate(row("name", "A", "packQuantity", "0"))).extracting(RowError::code)
                .containsExactly("CATALOG_PACK_QUANTITY_INVALID");
    }

    @Test
    void duplicatesUseTheCodeWhenThereIsOneAndTheNameAndPackOtherwise() {
        when(store.codeTaken(eq(TENANT), eq("P1"), any())).thenReturn(true);
        assertThat(validate(row("name", "A", "code", "P1"))).extracting(RowError::code)
                .containsExactly("CATALOG_ITEM_CODE_TAKEN");
        // With a code the name and pack are not compared.
        verify(store, org.mockito.Mockito.never()).namePackTaken(any(), anyString(), any(), any(), any());

        when(store.namePackTaken(eq(TENANT), eq("Syrup"), eq("Bottle"), eq(new BigDecimal("100")), any())).thenReturn(true);
        assertThat(validate(row("name", "Syrup", "packType", "Bottle", "packQuantity", "100"))).extracting(RowError::code)
                .containsExactly("CATALOG_ITEM_DUPLICATE");
    }

    @Test
    void duplicateKeysInAFileIgnoreCaseAndSpacing() {
        List<DuplicateKey> byCode = handler.duplicateKeys(row("name", "A", "code", "Ab-1"));
        assertThat(byCode).containsExactly(new DuplicateKey("code", "code:ab-1"));
        assertThat(handler.duplicateKeys(row("name", "Beta  Syrup", "packType", "Bottle")))
                .isEqualTo(handler.duplicateKeys(row("name", " beta syrup ", "packType", "bottle")));
        assertThat(handler.duplicateKeys(row("name", "Beta Syrup", "packType", "Bottle")))
                .isNotEqualTo(handler.duplicateKeys(row("name", "Beta Syrup", "packType", "Strip")));
    }

    @Test
    void createHandsTheTidiedValuesToTheCatalogCreatePath() {
        UUID maker = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        when(store.manufacturerByName(TENANT, "Acme")).thenReturn(Optional.of(new ItemStore.ManufacturerRef(maker, "Acme Labs", true)));
        when(creator.create(any(), eq("Acme Labs"))).thenReturn(id);

        UUID created = TenantContext.callAs(TENANT, null, () -> handler.create(row("name", " Alpha ", "manufacturerName",
                "Acme", "schedule", "h", "rxRequired", "YES", "packQuantity", "2.5", "code", "A1")));

        assertThat(created).isEqualTo(id);
        org.mockito.ArgumentCaptor<ItemStore.Values> values = org.mockito.ArgumentCaptor.forClass(ItemStore.Values.class);
        verify(creator).create(values.capture(), eq("Acme Labs"));
        assertThat(values.getValue()).isEqualTo(new ItemStore.Values("A1", "Alpha", null, null, null, null, maker, null,
                null, new BigDecimal("2.5"), null, "H", true, null, true, null));
    }

    @Test
    void aManufacturerThatVanishedBeforeCommitRejectsOnlyThatRow() {
        when(store.manufacturerByName(TENANT, "Gone")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> TenantContext.callAs(TENANT, null, () -> handler.create(row("name", "A", "manufacturerName", "Gone"))))
                .isInstanceOf(ImportRowRejected.class);
    }
}
