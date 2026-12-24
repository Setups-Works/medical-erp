package com.setupsworks.marunthagam.modules.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.setupsworks.marunthagam.modules.assistant.service.OutputGuard;
import com.setupsworks.marunthagam.modules.assistant.service.Redactor;

import org.junit.jupiter.api.Test;

/** AIA-08 / AIA-09 rules on made-up data: what must never leave, and which figures an answer may state. */
class AssistantGuardsUnitTest {

    @Test
    void personalNumbersEmailsAndNamesAreRemovedButBarcodesStay() {
        String out = Redactor.redact("Ravi Kumar (ravi@example.com, +91 98765 43210, 9876543210) Aadhaar 2345 6789 0123 ABHA 91-1234-5678-9012 "
                + "PAN ABCDE1234F GSTIN 33ABCDE1234F1Z5 barcode 8901234567890 qty 10", List.of("Ravi Kumar", "Al"));
        assertThat(out).doesNotContain("Ravi", "example.com", "98765", "2345 6789", "91-1234", "ABCDE1234F").contains("[name]", "[email]", "[phone]", "[id number]", "[pan]", "[gstin]", "8901234567890", "qty 10");
        // A name inside another word is not a name.
        assertThat(Redactor.redact("Ravindra sells Ravi", List.of("Ravi"))).isEqualTo("Ravindra sells [name]");
        assertThat(Redactor.redact(null, List.of())).isNull();
    }

    @Test
    void onlyFiguresTheToolsOrTheQuestionGaveMayBeStated() {
        List<String> results = List.of("[[2026-12-01, 3, 1,120.00, 134.40, 1254.40]]", "Total 18240.0000");
        assertThat(OutputGuard.grounded("Three bills came to ₹1,254.40 in all, worth 18,240.", "how are sales", results)).isTrue();
        assertThat(OutputGuard.grounded("About 1254 rupees over 3 bills.", "how are sales", results)).isTrue();
        assertThat(OutputGuard.grounded("Sales were 99,999.", "how are sales", results)).isFalse();
        assertThat(OutputGuard.grounded("In the next 60 days nothing expires.", "what expires in 60 days", List.of())).isTrue();
        assertThat(OutputGuard.grounded("Profit rose 12%.", "profit?", List.of())).isFalse();
    }
}
