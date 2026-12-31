package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.DrugReference.Interaction;
import com.setupsworks.marunthagam.modules.catalog.api.DrugReference.Medicine;
import com.setupsworks.marunthagam.modules.catalog.domain.DrugName;
import com.setupsworks.marunthagam.modules.catalog.mapper.MedicineReferenceMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.DrugNameRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.Label;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.LabelLookupException;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.Leaflet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

/** Labels are asked for by the US name, kept, and never asked for while a bill is being posted (CAT-21, CMP-13). */
class DrugReferenceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-23T06:00:00Z");
    private final DrugNameRepository names = mock(DrugNameRepository.class);
    private final DrugLabelReference labels = mock(DrugLabelReference.class);
    private final DrugReferenceService service = new DrugReferenceService(mock(ItemRepository.class), names, labels,
            Mappers.getMapper(MedicineReferenceMapper.class), Clock.fixed(NOW, ZoneOffset.UTC));
    private final Medicine fever = new Medicine(UUID.randomUUID(), "Feverfix", List.of("paracetamol"));
    private final Medicine thinner = new Medicine(UUID.randomUUID(), "Thintest", List.of("warfarin"));

    private static Label label(String generic, String interactions) {
        return new Label("set-" + generic, List.of(), List.of(generic), null, List.of(), null, null, null, null, "test", NOW,
                new Leaflet(null, null, null, interactions, null, null));
    }

    @BeforeEach
    void names() {
        DrugName paracetamol = mock(DrugName.class);
        when(paracetamol.getInnName()).thenReturn("paracetamol");
        when(paracetamol.getUsName()).thenReturn("acetaminophen");
        when(names.findByInnNameIn(any())).thenReturn(List.of(paracetamol));
        when(labels.search(eq("acetaminophen"), anyInt())).thenReturn(List.of(label("ACETAMINOPHEN AND CODEINE", "wrong one"),
                label("ACETAMINOPHEN", null)));
        when(labels.search(eq("warfarin"), anyInt())).thenReturn(List.of(label("WARFARIN SODIUM", "Acetaminophen may raise INR.")));
    }

    @Test
    void findsAnInteractionByTheUsNameAndKeepsTheLabels() {
        var first = service.interactions(List.of(fever, thinner), false);
        assertThat(first.complete()).isTrue();
        assertThat(first.found()).containsExactly(new Interaction(thinner.id(), fever.id(), "warfarin", "paracetamol"));
        assertThat(service.interactions(List.of(fever, thinner), true)).isEqualTo(first);
        verify(labels, times(1)).search(eq("warfarin"), anyInt());
    }

    @Test
    void whilePostingNothingIsFetched() {
        assertThat(service.interactions(List.of(fever, thinner), true).complete()).isFalse();
        verify(labels, never()).search(any(), anyInt());
    }

    @Test
    void aProviderThatIsDownIsNotNoInteractions() {
        when(labels.search(any(), anyInt())).thenThrow(new LabelLookupException(Failure.UNAVAILABLE, "down"));
        var r = service.interactions(List.of(fever, thinner), false);
        assertThat(r.found()).isEmpty();
        assertThat(r.complete()).isFalse();
    }
}
