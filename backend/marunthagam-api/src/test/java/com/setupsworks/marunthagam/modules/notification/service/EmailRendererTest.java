package com.setupsworks.marunthagam.modules.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Layout;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;

import org.junit.jupiter.api.Test;

class EmailRendererTest {

    private static final Layout LAYOUT = new Layout("Sent with Marunthagam.", "help@example.test", 1);
    private static final String LINK = "https://app.example.test/x?token=a&b=1";

    private static Rendered render(String body, Map<String, String> values, String link) {
        return EmailRenderer.render(new Draft("Hi {{name}}", "Hello {{name}}", body, "Open"), values, link, LAYOUT, null, "");
    }

    @Test
    void valuesAreEscapedAndNeverReadAsTemplateText() {
        Rendered r = render("From {{name}} and **{{other}}**", Map.of("name", "<b>A & B</b> {{other}}", "other", "**x**"), null);
        assertThat(r.html()).contains("From &lt;b&gt;A &amp; B&lt;/b&gt; {{other}} and").doesNotContain("<b>A");
        assertThat(r.html()).contains(">**x**</strong>");
        assertThat(r.text()).startsWith("From <b>A & B</b> {{other}} and **x**");
        assertThat(r.subject()).isEqualTo("Hi <b>A & B</b> {{other}}");
    }

    @Test
    void aSubjectCannotCarryAHeader() {
        assertThat(render("Some message", Map.of("name", "A\r\nBcc: x@example.test"), null).subject()).isEqualTo("Hi A Bcc: x@example.test");
    }

    @Test
    void detailsListsAndBoxes() {
        Rendered r = render("Date | {{date}}\nNote | {{note}}\n\n- one\n- two\n\n> {{key}}", Map.of("date", "01-01-2027", "key", "K-1"), null);
        assertThat(r.text()).startsWith("Date: 01-01-2027\n\n- one\n- two\n\n    K-1");
        assertThat(r.html()).contains(">01-01-2027</td>", "<li>one</li>", "K-1").doesNotContain("Note");
    }

    @Test
    void theButtonOpensOnlyWebLinks() {
        Rendered r = render("Some message", Map.of("name", "A"), LINK);
        assertThat(r.html()).contains("href=\"https://app.example.test/x?token=a&amp;b=1\"");
        assertThat(r.text()).contains("Open:\n" + LINK);
        assertThat(render("Some message", Map.of(), "javascript:alert(1)").html()).doesNotContain("javascript:");
    }

    @Test
    void lightThemeWithTheBusinessNameAndBothFooters() {
        Rendered r = EmailRenderer.render(new Draft("S", "H", "Message", null), Map.of(), null, LAYOUT, "Sri <Medicals>", "Line 1\nLine 2");
        assertThat(r.html()).contains("content=\"light only\"", "#0b6e5f", "Sri &lt;Medicals&gt;", "Line 1<br>Line 2", "mailto:help@example.test");
        assertThat(r.text()).endsWith("--\nLine 1\nLine 2\nSent with Marunthagam.\nNeed help? help@example.test");
    }
}
