package com.setupsworks.marunthagam.modules.purchase.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;

/**
 * A received email: who sent it, to whom, and the CSV and PDF files on it.
 *
 * @param key the same for the same message delivered twice
 */
record InboundMail(String key, String sender, String subject, List<String> recipients, List<BillFile> files) {

    record BillFile(String name, byte[] bytes) {
    }

    private static final int MAX_DEPTH = 5;

    static InboundMail parse(byte[] raw, int maxFiles) throws MessagingException, IOException {
        MimeMessage m = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(raw));
        List<String> recipients = new ArrayList<>();
        for (String header : new String[] { "To", "Cc", "Delivered-To", "X-Original-To" }) {
            String[] values = m.getHeader(header);
            for (String value : values == null ? new String[0] : values) {
                for (Address a : InternetAddress.parseHeader(value, false)) {
                    recipients.add(((InternetAddress) a).getAddress().toLowerCase(Locale.ROOT));
                }
            }
        }
        Address[] from = m.getFrom();
        String sender = from == null || from.length == 0 ? ""
                : ((InternetAddress) from[0]).getAddress().toLowerCase(Locale.ROOT);
        List<BillFile> files = new ArrayList<>();
        collect(m, files, maxFiles, 0);
        String id = m.getMessageID();
        return new InboundMail(sha256(id == null ? raw : id.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                cut(sender, 254), cut(clean(m.getSubject()), 300), recipients, files);
    }

    private static void collect(Part part, List<BillFile> out, int max, int depth)
            throws MessagingException, IOException {
        if (depth > MAX_DEPTH || out.size() >= max) {
            return;
        }
        if (part.isMimeType("multipart/*")) {
            MimeMultipart multi = (MimeMultipart) part.getContent();
            for (int i = 0; i < multi.getCount(); i++) {
                collect(multi.getBodyPart(i), out, max, depth + 1);
            }
            return;
        }
        String name = part.getFileName() == null ? null : clean(MimeUtility.decodeText(part.getFileName()));
        if (name != null && name.toLowerCase(Locale.ROOT).matches(".*\\.(csv|pdf)")) {
            try (var in = part.getInputStream()) {
                // Only the last path segment: the name is shown to people, never used as a path.
                out.add(new BillFile(cut(name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1),
                        255), in.readAllBytes()));
            }
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\p{Cntrl}", " ").trim();
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
