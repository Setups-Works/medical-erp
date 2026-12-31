package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory;
import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory.BankBranch;
import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory.IfscLookupException;
import com.setupsworks.marunthagam.modules.integrations.api.PincodeDirectory;
import com.setupsworks.marunthagam.modules.integrations.api.PincodeDirectory.PincodeLookupException;
import com.setupsworks.marunthagam.modules.integrations.api.PincodeDirectory.PostOffice;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup.Ifsc;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup.Pincode;
import com.setupsworks.marunthagam.modules.platform.repository.ReferenceRows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR-0021 (PIN) and ADR-0027 (IFSC) order: Marunthagam's own list first, then the online directory; answers cached, failures not. */
class ReferenceLookupServiceTest {

    private final ReferenceRows rows = mock(ReferenceRows.class);
    private final PincodeDirectory directory = mock(PincodeDirectory.class);
    private final IfscDirectory ifscDirectory = mock(IfscDirectory.class);
    private ReferenceLookupService service;

    @BeforeEach
    void setUp() {
        when(rows.pincode(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());
        when(rows.ifsc(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());
        when(rows.stateCodesByName()).thenReturn(Map.of("Delhi", "07"));
        service = new ReferenceLookupService(rows, directory, ifscDirectory,
                Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void ownListWinsAndTheDirectoryIsNotAsked() {
        Pincode own = new Pincode("600040", "33", "Chennai", List.of("Anna Nagar"));
        when(rows.pincode("600040")).thenReturn(Optional.of(own));

        assertThat(service.pincode(" 600040 ")).contains(own);
        verify(directory, never()).postOffices("600040");
    }

    @Test
    void missingPinsComeFromTheDirectoryOnce() {
        when(directory.postOffices("110001")).thenReturn(List.of(new PostOffice("Baroda House", "Central Delhi", "Delhi")));

        assertThat(service.pincode("110001")).contains(new Pincode("110001", "07", "Central Delhi", List.of("Baroda House")));
        assertThat(service.pincode("110001")).isPresent();
        verify(directory, times(1)).postOffices("110001");
    }

    @Test
    void anUnknownPinIsRememberedButAnOutageIsRetried() {
        when(directory.postOffices("999999")).thenReturn(List.of());
        assertThat(service.pincode("999999")).isEmpty();
        assertThat(service.pincode("999999")).isEmpty();
        verify(directory, times(1)).postOffices("999999");

        when(directory.postOffices("110002")).thenThrow(new PincodeLookupException("down"));
        assertThat(service.pincode("110002")).isEmpty();
        assertThat(service.pincode("110002")).isEmpty();
        verify(directory, times(2)).postOffices("110002");
    }

    @Test
    void ownIfscListWinsAndTheDirectoryIsNotAsked() {
        Ifsc own = new Ifsc("HDFC0001234", "HDFC Bank", "Anna Nagar", null, "Chennai", null, null);
        when(rows.ifsc("HDFC0001234")).thenReturn(Optional.of(own));

        assertThat(service.ifsc(" hdfc0001234 ")).contains(own);
        verify(ifscDirectory, never()).branch("HDFC0001234");
    }

    @Test
    void missingIfscsComeFromTheDirectoryOnce() {
        when(ifscDirectory.branch("KKBK0000469")).thenReturn(Optional.of(
                new BankBranch("Kotak Mahindra Bank", " ANNA NAGAR ", "3RD AVENUE", "CHENNAI", "NA", "TAMIL NADU")));

        Ifsc expected = new Ifsc("KKBK0000469", "Kotak Mahindra Bank", "ANNA NAGAR", "3RD AVENUE", "CHENNAI", null,
                "TAMIL NADU");
        assertThat(service.ifsc("kkbk0000469")).contains(expected);
        assertThat(service.ifsc("KKBK0000469")).contains(expected);
        verify(ifscDirectory, times(1)).branch("KKBK0000469");
    }

    @Test
    void anUnknownIfscIsRememberedButAnOutageIsRetried() {
        when(ifscDirectory.branch("KKBK0999999")).thenReturn(Optional.empty());
        assertThat(service.ifsc("KKBK0999999")).isEmpty();
        assertThat(service.ifsc("KKBK0999999")).isEmpty();
        verify(ifscDirectory, times(1)).branch("KKBK0999999");

        when(ifscDirectory.branch("KKBK0000470")).thenThrow(new IfscLookupException("down"));
        assertThat(service.ifsc("KKBK0000470")).isEmpty();
        assertThat(service.ifsc("KKBK0000470")).isEmpty();
        verify(ifscDirectory, times(2)).branch("KKBK0000470");
    }

    @Test
    void anAnswerWithoutABankOrBranchIsUnknown() {
        when(ifscDirectory.branch("KKBK0000471")).thenReturn(Optional.of(
                new BankBranch("Kotak Mahindra Bank", "NA", null, null, null, null)));
        assertThat(service.ifsc("KKBK0000471")).isEmpty();
    }

    @Test
    void aMalformedIfscNeverLeavesMeno() {
        assertThat(service.ifsc("HDFC1001234")).isEmpty();
        assertThat(service.ifsc("../x")).isEmpty();
        assertThat(service.ifsc(null)).isEmpty();
        verifyNoInteractions(ifscDirectory);
    }
}
