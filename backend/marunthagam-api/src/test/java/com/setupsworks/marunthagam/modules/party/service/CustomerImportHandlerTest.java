package com.setupsworks.marunthagam.modules.party.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.modules.party.domain.PartyDetails;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** The customer import's row rules without a database: the table's rules, GSTIN and state checks, duplicates. */
class CustomerImportHandlerTest {

    private static final UUID TENANT = UUID.randomUUID();

    private final PartyRepository store = mock(PartyRepository.class);
    private final PartyCreateService creator = mock(PartyCreateService.class);
    private final TenantFacade tenants = mock(TenantFacade.class);
    private final CustomerImportHandler handler = new CustomerImportHandler(store, creator, tenants,
            Validation.buildDefaultValidatorFactory().getValidator());

    /** A GSTIN with a correct check character for a given 14 character start. */
    private static String gstin(String first14) {
        for (char c : "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()) {
            String candidate = first14 + c;
            if (Gstin.hasValidFormat(candidate) && Gstin.hasValidCheckCharacter(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("no check character for " + first14);
    }

    private static ImportRow row(String... pairs) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put(pairs[i], pairs[i + 1]);
        }
        return new ImportRow(2, values);
    }

    private List<RowError> validate(ImportRow row) {
        when(tenants.isActiveState("33")).thenReturn(true);
        when(tenants.isActiveState("29")).thenReturn(true);
        return TenantContext.callAs(TENANT, null, () -> handler.validate(row));
    }

    @Test
    void describesItself() {
        assertThat(handler.type()).isEqualTo("customers");
        assertThat(handler.permission()).isEqualTo("party.customer.create");
        assertThat(handler.columns()).filteredOn(ImportColumn::required).extracting(ImportColumn::key)
                .containsExactly("name");
        assertThat(handler.columns()).extracting(ImportColumn::key).doesNotHaveDuplicates();
    }

    @Test
    void aMinimalRowAndAFullRowAreValid() {
        assertThat(validate(row("name", "Example Distributors"))).isEmpty();
        assertThat(validate(row("name", "Example Distributors", "code", "SUP/1", "gstin", gstin("33ABCDE1234F1Z"),
                "stateCode", "33", "phone", "9876543210", "creditDays", "30"))).isEmpty();
    }

    @Test
    void everyProblemComesBackAtOnce() {
        List<RowError> errors = validate(row("name", "", "code", "bad code!", "phone", "12345", "creditDays", "-3",
                "stateCode", "ABC"));
        assertThat(errors).extracting(e -> e.field() + ":" + e.code()).containsExactlyInAnyOrder("name:NOT_BLANK",
                "code:PATTERN", "phone:PATTERN", "creditDays:PATTERN", "stateCode:PATTERN");
        assertThat(errors).extracting(RowError::message).contains("Customer name is required.",
                "Enter a 10 digit mobile number starting with 6 to 9.");
    }

    @Test
    void gstinIsCheckedForCheckCharacterStateAndAgreementWithTheStateColumn() {
        String good = gstin("33ABCDE1234F1Z");
        String wrongCheck = good.substring(0, 14) + (good.charAt(14) == 'A' ? 'B' : 'A');
        assertThat(validate(row("name", "A", "gstin", wrongCheck))).extracting(RowError::code)
                .containsExactly("PARTY_GSTIN_CHECK_FAILED");
        assertThat(validate(row("name", "A", "gstin", good, "stateCode", "29"))).extracting(RowError::code)
                .containsExactly("PARTY_STATE_GSTIN_MISMATCH");
        // A state that isn't active makes the GSTIN refused.
        String other = gstin("99ABCDE1234F1Z");
        assertThat(validate(row("name", "A", "gstin", other))).extracting(RowError::code)
                .containsExactly("PARTY_GSTIN_STATE_UNKNOWN");
        assertThat(validate(row("name", "A", "stateCode", "98"))).extracting(RowError::code)
                .containsExactly("PARTY_STATE_UNKNOWN");
    }

    @Test
    void aLowerCaseGstinIsAccepted() {
        assertThat(validate(row("name", "A", "gstin", gstin("33ABCDE1234F1Z").toLowerCase()))).isEmpty();
    }

    @Test
    void existingNameGstinAndCodeAreReportedPerColumn() {
        String g = gstin("33ABCDE1234F1Z");
        when(store.nameTaken(TENANT, PartyType.CUSTOMER, "Acme", null)).thenReturn(true);
        when(store.existsByTenantIdAndTypeAndGstin(TENANT, PartyType.CUSTOMER, g)).thenReturn(true);
        when(store.codeTaken(TENANT, "S1")).thenReturn(true);
        assertThat(validate(row("name", "Acme", "gstin", g, "code", "S1"))).extracting(RowError::code)
                .containsExactlyInAnyOrder("PARTY_CUSTOMER_NAME_TAKEN", "PARTY_CUSTOMER_GSTIN_TAKEN", "PARTY_CODE_TAKEN");
    }

    @Test
    void duplicateKeysIgnoreCaseAndSpacesInTheFile() {
        List<DuplicateKey> a = handler.duplicateKeys(row("name", "Ram  Kumar", "code", "C1", "gstin", "33abcde1234f1z5"));
        List<DuplicateKey> b = handler.duplicateKeys(row("name", "ram kumar", "code", "c1", "gstin", "33ABCDE1234F1Z5",
                "type", "CUSTOMER"));
        assertThat(a).isEqualTo(b).hasSize(3);
        assertThat(handler.duplicateKeys(row("name", ""))).extracting(DuplicateKey::field).isEmpty();
    }

    @Test
    void aCustomerAndARetailerOfTheSameNameDoNotCollideInTheFile() {
        List<DuplicateKey> customer = handler.duplicateKeys(row("name", "Same Name", "gstin", "33ABCDE1234F1Z5"));
        List<DuplicateKey> retailer = handler.duplicateKeys(row("name", "Same Name", "gstin", "33ABCDE1234F1Z5",
                "type", "retailer"));
        assertThat(customer).doesNotContainAnyElementsOf(retailer);
    }

    @Test
    void typeIsCustomerOrRetailerInAnyCaseAndEmptyMeansCustomer() {
        assertThat(validate(row("name", "A"))).isEmpty();
        assertThat(validate(row("name", "A", "type", "customer"))).isEmpty();
        assertThat(validate(row("name", "A", "type", "RETAILER"))).isEmpty();
        assertThat(validate(row("name", "A", "type", "Doctor"))).extracting(e -> e.field() + ":" + e.code())
                .containsExactly("type:PARTY_TYPE_INVALID");
    }

    @Test
    void aRetailerWithoutGstinIsAllowedAndTheTypeGoesToTheDuplicateChecks() {
        assertThat(validate(row("name", "Wholesale Shop", "type", "Retailer"))).isEmpty();
        when(store.nameTaken(TENANT, PartyType.RETAILER, "Acme", null)).thenReturn(true);
        assertThat(validate(row("name", "Acme", "type", "retailer"))).extracting(RowError::code)
                .containsExactly("PARTY_CUSTOMER_NAME_TAKEN");
        // The same name as a retailer does not stop a Customer row.
        assertThat(validate(row("name", "Acme"))).isEmpty();
    }

    @Test
    void createTakesTheStateFromTheGstinAndPassesNumbers() {
        String g = gstin("33ABCDE1234F1Z");
        UUID id = UUID.randomUUID();
        when(creator.create(any())).thenReturn(id);
        TenantContext.callAs(TENANT, null,
                () -> assertThat(handler.create(row("name", "A", "gstin", g, "creditDays", "15"))).isEqualTo(id));
        verify(creator).create(new PartyDetails(PartyType.CUSTOMER, null, null, "A", null, null, g, "33", null, null, 15, null));
    }

    @Test
    void createPassesTheRetailerType() {
        when(creator.create(any())).thenReturn(UUID.randomUUID());
        TenantContext.callAs(TENANT, null, () -> handler.create(row("name", "Shop", "type", "Retailer")));
        verify(creator).create(new PartyDetails(PartyType.RETAILER, null, null, "Shop", null, null, null, null, null, null, null, null));
    }

    @Test
    void aClashAtInsertTimeRejectsTheRowOnly() {
        when(creator.create(any())).thenThrow(new DataIntegrityViolationException("ux_party_tenant_type_name"));
        assertThatThrownBy(() -> TenantContext.callAs(TENANT, null, () -> handler.create(row("name", "A"))))
                .isInstanceOf(ImportRowRejected.class);
    }
}
