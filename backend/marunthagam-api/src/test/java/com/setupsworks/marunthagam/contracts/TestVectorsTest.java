package com.setupsworks.marunthagam.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Java side of the calculation parity gate (Hub #377, contracts/AGENTS.md). Loads every case in contracts/test-vectors/**
 * and writes target/vector-parity/java.json, which scripts/vectors/check-parity.mjs compares with the TypeScript run.
 *
 * <p>The Java calculators live in the api packages of taxation, pricing, sales, payment, party, accounting and inventory
 * and are registered in {@link VectorEngine}. contracts/parity/java-pending.txt is a ratchet, not a skip: a vector missing from both the engine and the
 * ledger fails, a vector that now passes but is still listed fails (remove it), and the checker prints the pending count
 * on every run. When a Java calculator lands, register it in ENGINE and delete the matching ledger lines in the same PR.
 */
class TestVectorsTest {

    private static final Path VECTORS = Path.of("../../contracts/test-vectors");
    private static final Path LEDGER = Path.of("../../contracts/parity/java-pending.txt");
    private static final Path REPORT = Path.of("target/vector-parity/java.json");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Vector function name (input.fn, or "invoice" when absent) to its Java implementation (see {@link VectorEngine}). */
    private static final Map<String, Function<JsonNode, JsonNode>> ENGINE = VectorEngine.ENGINE;

    @Test
    void everyVectorIsPassedOrListedAsPending() throws IOException {
        Map<String, JsonNode> vectors = load();
        assertThat(vectors).as("vector files found under %s", VECTORS.toAbsolutePath().normalize()).isNotEmpty();
        Set<String> pending = ledger();

        List<String> passed = new ArrayList<>();
        List<String> stillPending = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        vectors.forEach((key, vector) -> {
            String fn = vector.path("input").path("fn").asString("invoice");
            Function<JsonNode, JsonNode> impl = ENGINE.get(fn);
            if (impl == null) {
                if (pending.contains(key)) {
                    stillPending.add(key);
                } else {
                    problems.add("No Java implementation and not in java-pending.txt: " + key);
                }
            } else if (impl.apply(vector.path("input")).equals(vector.path("expected"))) {
                passed.add(key);
                if (pending.contains(key)) {
                    problems.add("Passes in Java but still listed in java-pending.txt (remove it): " + key);
                }
            } else {
                problems.add("Java result differs from expected: " + key);
            }
        });
        pending.stream().filter(k -> !vectors.containsKey(k)).forEach(k -> problems.add("java-pending.txt names an unknown vector: " + k));

        write(vectors.size(), passed, stillPending);
        if (!problems.isEmpty()) {
            fail(String.join(System.lineSeparator(), problems));
        }
    }

    private static Map<String, JsonNode> load() throws IOException {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(VECTORS)) {
            files = walk.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        for (Path file : files) {
            String rel = VECTORS.relativize(file).toString().replace('\\', '/');
            int index = 0;
            // Names repeat inside a file, so the position is part of the key.
            for (JsonNode c : JSON.readTree(Files.readString(file))) {
                String key = rel + "#" + index++ + "::" + c.path("featureId").asString("") + " · " + c.path("name").asString("");
                if (out.put(key, c) != null) {
                    fail("Duplicate vector key " + key);
                }
            }
        }
        return out;
    }

    private static Set<String> ledger() throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        for (String line : Files.readAllLines(LEDGER)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                keys.add(line.strip());
            }
        }
        return keys;
    }

    private static void write(int total, List<String> passed, List<String> pending) throws IOException {
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, JSON.writerWithDefaultPrettyPrinter()
                .writeValueAsString(Map.of("total", total, "passed", passed, "pending", pending)));
    }
}
