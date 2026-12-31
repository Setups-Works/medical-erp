package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.jpa.domain.Specification;

/** The medicine import's row rules without a database: the same messages as the form, never a silent master. */
class ItemImportHandlerTest {

    private static final UUID TENANT = UUID.randomUUID();

    private final ItemRepository items = mock(ItemRepository.class);
    private final ManufacturerRepository companies = mock(ManufacturerRepository.class);
    private final ManufacturerService masters = mock(ManufacturerService.class);
    private final DrugScheduleList schedules = mock(DrugScheduleList.class);
    private final ItemCreateService creator = mock(ItemCreateService.class);
    private final ItemImportHandler handler = new ItemImportHandler(items, companies, masters, schedules,
            creator, Validation.buildDefaultValidatorFactory().getValidator());

    private static ImportRow row(String... pairs) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put(pairs[i], pairs[i + 1]);
        }
        return new ImportRow(2, values);
    }

    private static Manufacturer maker(boolean active) {
        Manufacturer m = mock(Manufacturer.class);
        when(m.isActive()).thenReturn(active);
        return m;
    }

    private List<RowError> validate(ImportRow row) {
        when(schedules.contains(anyString())).thenAnswer(c -> List.of("OTC", "H").contains(c.<String>getArgument(0)));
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
        when(companies.findByName(TENANT, "Nobody Ltd")).thenReturn(Optional.empty());
        Manufacturer sleepy = maker(false);
        when(companies.findByName(TENANT, "Sleepy")).thenReturn(Optional.of(sleepy));

        assertThat(validate(row("name", "A", "manufacturerName", "Nobody Ltd"))).extracting(RowError::code)
                .containsExactly("CATALOG_MANUFACTURER_UNKNOWN");
        assertThat(validate(row("name", "A", "manufacturerName", "Sleepy"))).extracting(RowError::code)
                .containsExactly("CATALOG_MANUFACTURER_INACTIVE");
        verifyNoInteractions(masters);
    }

    @Test
    void aZeroPackQuantityIsRefusedLikeTheForm() {
        assertThat(validate(row("name", "A", "packQuantity", "0"))).extracting(RowError::code)
                .containsExactly("CATALOG_PACK_QUANTITY_INVALID");
    }

    @Test
    void duplicatesUseTheCodeWhenThereIsOneAndTheNameAndPackOtherwise() {
        when(items.codeInUse(TENANT, "P1")).thenReturn(true);
        assertThat(validate(row("name", "A", "code", "P1"))).extracting(RowError::code)
                .containsExactly("CATALOG_ITEM_CODE_TAKEN");
        // With a code the name and pack are not compared.
        verify(items, never()).exists(ArgumentMatchers.<Specification<Item>>any());

        when(items.exists(ArgumentMatchers.<Specification<Item>>any())).thenReturn(true);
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
        Manufacturer acme = maker(true);        UUID id = UUID.randomUUID();
        when(companies.findByName(TENANT, "Acme")).thenReturn(Optional.of(acme));
        when(creator.create(any())).thenReturn(id);

        UUID created = TenantContext.callAs(TENANT, null, () -> handler.create(row("name", " Alpha ", "manufacturerName",
                "Acme", "schedule", "h", "rxRequired", "YES", "packQuantity", "2.5", "code", "A1")));

        assertThat(created).isEqualTo(id);
        org.mockito.ArgumentCaptor<ItemDetails> values = org.mockito.ArgumentCaptor.forClass(ItemDetails.class);
        verify(creator).create(values.capture());
        assertThat(values.getValue()).isEqualTo(new ItemDetails("A1", "Alpha", null, null, null, null, acme, null,
                null, new BigDecimal("2.5"), null, "H", true, null, true, null));
    }

    @Test
    void aManufacturerThatVanishedBeforeCommitRejectsOnlyThatRow() {
        when(companies.findByName(TENANT, "Gone")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> TenantContext.callAs(TENANT, null, () -> handler.create(row("name", "A", "manufacturerName", "Gone"))))
                .isInstanceOf(ImportRowRejected.class);
    }
}
