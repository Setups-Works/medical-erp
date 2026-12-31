package com.setupsworks.marunthagam.modules.notification.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Layout;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;

import org.springframework.web.util.HtmlUtils;

/**
 * Turns a template and its values into one finished email: "paper and ink" in the light theme only, whatever theme the
 * reader's mail app uses. Colours are the light values of packages/ui tokens.css, written out because mail apps read
 * neither CSS variables nor style sheets reliably; layout is tables for the same reason.
 *
 * <p>Values are always escaped and never read as template text, so a customer called "{{link}}" or "&lt;b&gt;" stays a name.
 */
final class EmailRenderer {

    static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9]*)\\s*}}");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern WEB_LINK = Pattern.compile("^https?://[^\\s\"<>]+$");

    private static final String PAPER = "#fbfbfa";
    private static final String RAISED = "#ffffff";
    private static final String SIDE = "#f6f6f4";
    private static final String INK = "#16181a";
    private static final String INK_2 = "#4a4f54";
    private static final String INK_3 = "#696f75";
    private static final String LINE = "#ebebe8";
    private static final String ACCENT = "#0b6e5f";
    private static final String SANS = "Geist,-apple-system,'Segoe UI',Roboto,Helvetica,Arial,sans-serif";
    private static final String MONO = "'Geist Mono',Menlo,Consolas,monospace";
    private static final String BRAND = "'Instrument Serif',Georgia,'Times New Roman',serif";

    private enum Kind { TEXT, LIST, DETAILS, BOX }

    private record Block(Kind kind, List<String> lines) {
    }

    private EmailRenderer() {
    }

    /**
     * @param business the business the email comes from, shown at the top; null shows Marunthagam's own name
     * @param extraFooter a business's own footer lines, or blank
     */
    static Rendered render(Draft t, Map<String, String> values, String link, Layout layout, String business, String extraFooter) {
        String subject = plain(t.subject(), values).replaceAll("\\p{Cntrl}+", " ").strip();
        List<Block> blocks = blocks(t.body(), values);
        boolean button = t.buttonLabel() != null && link != null && WEB_LINK.matcher(link).matches();
        return new Rendered(subject, html(t, values, blocks, button ? link : null, layout, business, extraFooter, subject),
                text(t, values, blocks, button ? link : null, layout, extraFooter));
    }

    // ---------------------------------------------------------------- the template's own small format

    private static List<Block> blocks(String body, Map<String, String> values) {
        List<Block> out = new ArrayList<>();
        for (String part : body.replace("\r\n", "\n").split("\n[ \t]*\n")) {
            Block open = null;
            for (String raw : part.split("\n")) {
                String line = raw.strip();
                Kind kind = line.startsWith("- ") ? Kind.LIST : line.startsWith("> ") ? Kind.BOX
                        : line.contains(" | ") ? Kind.DETAILS : Kind.TEXT;
                // A detail with an empty value, or a line that is only empty values, is left out.
                String filled = plain(kind == Kind.DETAILS ? line.substring(line.indexOf(" | ") + 3)
                        : kind == Kind.TEXT ? line : line.substring(2), values);
                if (filled.isBlank()) {
                    continue;
                }
                if (open == null || open.kind() != kind) {
                    open = new Block(kind, new ArrayList<>());
                    out.add(open);
                }
                open.lines().add(kind == Kind.LIST || kind == Kind.BOX ? line.substring(2) : line);
            }
        }
        return out;
    }

    private static String fill(String template, Map<String, String> values, java.util.function.UnaryOperator<String> change) {
        return PLACEHOLDER.matcher(template).replaceAll(m ->
                Matcher.quoteReplacement(change.apply(values.getOrDefault(m.group(1), ""))));
    }

    private static String plain(String template, Map<String, String> values) {
        return fill(BOLD.matcher(template).replaceAll("$1"), values, v -> v);
    }

    private static String rich(String template, Map<String, String> values) {
        return fill(BOLD.matcher(escape(template)).replaceAll("<strong style=\"color:" + INK + "\">$1</strong>"), values,
                v -> escape(v.strip()).replace("\r\n", "\n").replace("\n", "<br>"));
    }

    private static String escape(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }

    // ---------------------------------------------------------------- HTML

    private static String html(Draft t, Map<String, String> values, List<Block> blocks, String link, Layout layout,
            String business, String extraFooter, String subject) {
        StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("<meta name=\"color-scheme\" content=\"light only\"><meta name=\"supported-color-schemes\" content=\"light\">")
                .append("<title>").append(escape(subject)).append("</title></head>")
                .append("<body style=\"margin:0;padding:0;background:").append(PAPER).append(";color-scheme:light only\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" bgcolor=\"").append(PAPER)
                .append("\" style=\"background:").append(PAPER).append("\"><tr><td align=\"center\" style=\"padding:32px 16px\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:560px;font-family:")
                .append(SANS).append("\">");
        h.append("<tr><td style=\"padding:0 4px 18px;color:").append(INK);
        if (business == null || business.isBlank()) {
            h.append(";font-family:").append(BRAND).append(";font-size:26px;line-height:1.2\">Marunthagam");
        } else {
            h.append(";font-size:17px;font-weight:600;letter-spacing:-0.01em;line-height:1.3\">").append(escape(business.strip()));
        }
        h.append("</td></tr><tr><td bgcolor=\"").append(RAISED).append("\" style=\"background:").append(RAISED)
                .append(";border:1px solid ").append(LINE).append(";border-top:3px solid ").append(ACCENT)
                .append(";border-radius:12px;padding:28px 24px\">")
                .append("<h1 style=\"margin:0 0 16px;font-size:22px;line-height:1.25;font-weight:600;letter-spacing:-0.022em;color:")
                .append(INK).append("\">").append(rich(t.heading(), values)).append("</h1>");
        blocks.forEach(b -> block(h, b, values));
        if (link != null) {
            String href = escape(link);
            h.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:22px 0 18px\"><tr><td bgcolor=\"")
                    .append(ACCENT).append("\" style=\"background:").append(ACCENT).append(";border-radius:8px\"><a href=\"").append(href)
                    .append("\" style=\"display:inline-block;padding:12px 20px;font-size:15px;font-weight:500;color:").append(RAISED)
                    .append(";text-decoration:none\">").append(rich(t.buttonLabel(), values)).append("</a></td></tr></table>")
                    .append("<p style=\"margin:0;font-size:12.5px;line-height:1.5;color:").append(INK_3)
                    .append("\">Button not working? Open this link:<br><a href=\"").append(href).append("\" style=\"color:")
                    .append(ACCENT).append(";word-break:break-all\">").append(href).append("</a></p>");
        }
        h.append("</td></tr><tr><td style=\"padding:18px 4px 0;font-size:12.5px;line-height:1.6;color:").append(INK_3).append("\">");
        if (extraFooter != null && !extraFooter.isBlank()) {
            h.append(lines(extraFooter)).append("<br>");
        }
        h.append(lines(layout.footerText()));
        if (layout.supportEmail() != null) {
            String mail = escape(layout.supportEmail());
            h.append("<br>Need help? <a href=\"mailto:").append(mail).append("\" style=\"color:").append(ACCENT).append("\">")
                    .append(mail).append("</a>");
        }
        return h.append("</td></tr></table></td></tr></table></body></html>").toString();
    }

    private static String lines(String text) {
        return escape(text.strip()).replace("\r\n", "\n").replace("\n", "<br>");
    }

    private static void block(StringBuilder h, Block b, Map<String, String> values) {
        switch (b.kind()) {
            case TEXT -> h.append("<p style=\"margin:0 0 14px;font-size:15px;line-height:1.6;color:").append(INK_2).append("\">")
                    .append(String.join("<br>", b.lines().stream().map(l -> rich(l, values)).toList())).append("</p>");
            case LIST -> {
                h.append("<ul style=\"margin:0 0 14px;padding:0 0 0 20px;font-size:15px;line-height:1.6;color:").append(INK_2).append("\">");
                b.lines().forEach(l -> h.append("<li>").append(rich(l, values)).append("</li>"));
                h.append("</ul>");
            }
            case BOX -> h.append("<div style=\"margin:0 0 14px;padding:14px 16px;background:").append(SIDE).append(";border:1px solid ")
                    .append(LINE).append(";border-radius:8px;font-family:").append(MONO)
                    .append(";font-size:15px;line-height:1.5;word-break:break-all;color:").append(INK).append("\">")
                    .append(String.join("<br>", b.lines().stream().map(l -> rich(l, values)).toList())).append("</div>");
            case DETAILS -> {
                h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 0 16px;border-top:1px solid ")
                        .append(LINE).append("\">");
                for (String l : b.lines()) {
                    int at = l.indexOf(" | ");
                    h.append("<tr><td valign=\"top\" style=\"padding:9px 12px 9px 0;border-bottom:1px solid ").append(LINE)
                            .append(";font-size:13.5px;line-height:1.5;color:").append(INK_3).append("\">").append(rich(l.substring(0, at), values))
                            .append("</td><td valign=\"top\" align=\"right\" style=\"padding:9px 0;border-bottom:1px solid ").append(LINE)
                            .append(";font-size:14px;line-height:1.5;color:").append(INK).append("\">").append(rich(l.substring(at + 3), values))
                            .append("</td></tr>");
                }
                h.append("</table>");
            }
        }
    }

    // ---------------------------------------------------------------- plain text, for mail apps that show no HTML

    private static String text(Draft t, Map<String, String> values, List<Block> blocks, String link, Layout layout, String extraFooter) {
        List<String> parts = new ArrayList<>();
        for (Block b : blocks) {
            parts.add(String.join("\n", b.lines().stream().map(l -> switch (b.kind()) {
                case TEXT -> plain(l, values).strip();
                case LIST -> "- " + plain(l, values).strip();
                case BOX -> "    " + plain(l, values).strip();
                case DETAILS -> plain(l.substring(0, l.indexOf(" | ")), values) + ": " + plain(l.substring(l.indexOf(" | ") + 3), values);
            }).toList()));
        }
        if (link != null) {
            parts.add(plain(t.buttonLabel(), values) + ":\n" + link);
        }
        StringBuilder footer = new StringBuilder("--\n");
        if (extraFooter != null && !extraFooter.isBlank()) {
            footer.append(extraFooter.strip()).append('\n');
        }
        footer.append(layout.footerText().strip());
        if (layout.supportEmail() != null) {
            footer.append("\nNeed help? ").append(layout.supportEmail());
        }
        parts.add(footer.toString());
        return String.join("\n\n", parts);
    }
}
