package com.setupsworks.marunthagam.modules.hospital.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import tools.jackson.databind.JsonNode;

/** Reads a FHIR R4 Bundle of MedicationRequests (INT-07: what an ABDM integrator passes on; INT-08: EMRs that speak FHIR). */
public final class FhirPrescription {

    private FhirPrescription() {
    }

    public record Line(String name, BigDecimal quantity, String instructions) {
    }

    public record Parsed(String reference, String patientName, String gender, String mobile, String abhaNumber, String doctorName,
            String doctorRegistration, LocalDate issuedOn, List<Line> lines) {
    }

    /** @throws IllegalArgumentException with a sentence for the sender when the bundle can't be used */
    public static Parsed read(JsonNode bundle) {
        if (!"Bundle".equals(text(bundle.path("resourceType")))) {
            throw new IllegalArgumentException("Send a FHIR Bundle.");
        }
        String reference = firstOf(text(bundle.path("identifier").path("value")), text(bundle.path("id")));
        String patient = null;
        String gender = null;
        String mobile = null;
        String abha = null;
        String doctor = null;
        String registration = null;
        LocalDate issuedOn = null;
        List<Line> lines = new ArrayList<>();
        for (JsonNode entry : bundle.path("entry")) {
            JsonNode r = entry.path("resource");
            String type = text(r.path("resourceType"));
            if ("Patient".equals(type)) {
                patient = name(r);
                gender = text(r.path("gender"));
                for (JsonNode t : r.path("telecom")) {
                    if ("phone".equals(text(t.path("system")))) {
                        mobile = text(t.path("value"));
                    }
                }
                for (JsonNode id : r.path("identifier")) {
                    String system = firstOf(text(id.path("system")), "").toLowerCase(Locale.ROOT);
                    if (system.contains("abha") || system.contains("healthid")) {
                        abha = text(id.path("value"));
                    }
                }
            } else if ("Practitioner".equals(type)) {
                doctor = name(r);
                registration = text(r.path("identifier").path(0).path("value"));
            } else if ("MedicationRequest".equals(type)) {
                JsonNode concept = r.path("medicationCodeableConcept");
                String medicine = firstOf(text(concept.path("text")), text(concept.path("coding").path(0).path("display")));
                JsonNode quantity = r.path("dispenseRequest").path("quantity").path("value");
                lines.add(new Line(medicine, quantity.isNumber() ? quantity.decimalValue() : null, text(r.path("dosageInstruction").path(0).path("text"))));
                String authored = text(r.path("authoredOn"));
                if (issuedOn == null && authored != null && authored.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
                    issuedOn = LocalDate.parse(authored.substring(0, 10));
                }
            }
        }
        if (reference == null || patient == null || lines.isEmpty() || lines.stream().anyMatch(l -> l.name() == null)) {
            throw new IllegalArgumentException("The bundle needs an identifier, a Patient with a name and named MedicationRequests.");
        }
        return new Parsed(reference, patient, gender, mobile, abha, doctor, registration, issuedOn, lines);
    }

    private static String name(JsonNode person) {
        JsonNode n = person.path("name").path(0);
        String full = text(n.path("text"));
        if (full != null) {
            return full;
        }
        StringBuilder b = new StringBuilder();
        n.path("given").forEach(g -> b.append(g.asString()).append(' '));
        b.append(firstOf(text(n.path("family")), ""));
        return b.toString().isBlank() ? null : b.toString().strip();
    }

    private static String text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() ? node.asString().strip() : null;
    }

    private static String firstOf(String a, String b) {
        return a != null ? a : b;
    }
}
