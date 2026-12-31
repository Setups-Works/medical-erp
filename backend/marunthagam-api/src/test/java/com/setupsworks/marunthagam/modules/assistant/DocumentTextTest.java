package com.setupsworks.marunthagam.modules.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.setupsworks.marunthagam.modules.assistant.service.DocumentText;

import org.junit.jupiter.api.Test;

/** AIA-12: what can be read from an upload and how it is cut into pieces that keep their page. */
class DocumentTextTest {

    @Test
    void piecesAreCutAtSpacesOverlapAndKeepTheirPage() {
        var pieces = DocumentText.pieces(List.of("alpha bravo charlie delta echo foxtrot golf hotel", "  ", "india"), 20, 6);
        assertThat(pieces).allSatisfy(p -> assertThat(p.text().length()).isLessThanOrEqualTo(20));
        assertThat(pieces.getFirst().text()).isEqualTo("alpha bravo charlie");
        assertThat(pieces.getLast()).isEqualTo(new DocumentText.Piece(3, "india"));
        assertThat(String.join(" ", pieces.stream().map(DocumentText.Piece::text).toList())).contains("hotel");
        // A word longer than a piece still ends.
        assertThat(DocumentText.pieces(List.of("x".repeat(50)), 20, 25)).isNotEmpty();
    }

    @Test
    void onlyTextAndPdfAreRead() {
        assertThat(DocumentText.pages("நன்றி note".getBytes(StandardCharsets.UTF_8), 1)).containsExactly("நன்றி note");
        assertThatThrownBy(() -> DocumentText.pages(new byte[] { (byte) 0xff, 0, 1 }, 1)).isInstanceOf(DocumentText.Unreadable.class);
        assertThatThrownBy(() -> DocumentText.pages("%PDF-broken".getBytes(StandardCharsets.UTF_8), 1)).isInstanceOf(DocumentText.Unreadable.class);
    }
}
