package com.example.hallucinationdetector.evaluation;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Case;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Dataset;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Reference;

/** Exercises the real checked-in pack and guards against misleading benchmark scoring. */
class FeverEvaluationTest {
    @TempDir Path temp;
    private final FeverDatasetLoader loader = new FeverDatasetLoader("");
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void bundledPackLoadsAllOriginalCasesAndHonestDenominator() throws IOException {
        Dataset dataset = loader.load();
        var report = new FeverEvaluationService(loader).evaluate();
        assertEquals(20, dataset.cases().size());
        assertEquals(14, report.evaluated());
        assertEquals(6, report.excluded());
        assertEquals(7, dataset.labelCount("SUPPORTS"));
        assertEquals(7, dataset.labelCount("REFUTES"));
        assertEquals(6, dataset.labelCount("NOT ENOUGH INFO"));
        long independentlyCorrect = report.results().stream().filter(r -> r.sample().eligible()
                && r.sample().expected().equals(r.predicted())).count();
        assertEquals(independentlyCorrect, report.correct());
        assertEquals(100.0 * independentlyCorrect / 14, report.accuracy());
        assertTrue(report.results().stream().filter(r -> !r.sample().eligible())
                .allMatch(r -> r.predicted().equals("Not evaluated") && r.usedEvidence().isEmpty()));
        System.out.printf("FEVER diagnostic: %d/%d correct, %.1f%%, %d unresolved, %d excluded%n",
                report.correct(), report.evaluated(), report.accuracy(), report.unresolved(), report.excluded());
    }

    @Test
    void changingExpectedLabelDoesNotChangeCheckerPrediction() {
        Case supported = sample(1, "IPv4 uses 32 bits.", "SUPPORTS", true, "IPv4 uses 32 bits.");
        Case differentGold = sample(2, supported.claim(), "REFUTES", true, "IPv4 uses 32 bits.");
        var report = new FeverEvaluationService(loader).evaluate(new Dataset(List.of(supported, differentGold), "test"));
        assertEquals("SUPPORTS", report.results().get(0).predicted());
        assertEquals(report.results().get(0).predicted(), report.results().get(1).predicted());
        assertEquals(1, report.correct());
        assertEquals(50, report.accuracy());
    }

    @Test
    void unresolvedPredictionsStayInDenominatorAndExcludedCasesAreNeverChecked() {
        Case unresolved = sample(1, "Python was created by Guido.", "SUPPORTS", true, "Unrelated text.");
        // Matching context must not turn an excluded row into a correct prediction.
        Case excluded = sample(2, "IPv4 uses 32 bits.", "NOT ENOUGH INFO", false, "IPv4 uses 32 bits.");
        var report = new FeverEvaluationService(loader).evaluate(new Dataset(List.of(unresolved, excluded), "test"));
        assertEquals(1, report.evaluated());
        assertEquals(1, report.unresolved());
        assertEquals(0, report.accuracy());
        assertEquals("Not evaluated", report.results().get(1).predicted());
    }

    @Test
    void unixDownloadLineEndingsLoadTheSameDataset() throws IOException {
        copyPack();
        rewriteLineEndings("\n");
        assertEquivalentPack();
    }

    @Test
    void windowsCheckoutLineEndingsLoadTheSameDataset() throws IOException {
        copyPack();
        rewriteLineEndings("\r\n");
        assertEquivalentPack();
    }

    @Test
    void mixedLineEndingsLoadTheSameDataset() throws IOException {
        copyPack();
        rewriteLineEndings("\n");
        for (String name : List.of("fever_sample_20.jsonl", "fever_sample_20_evidence.jsonl")) {
            Path path = temp.resolve(name);
            Files.writeString(path, Files.readString(path).replaceFirst("\n", "\r\n"));
        }
        assertEquivalentPack();
    }

    @Test
    void otherByteChangesAreStillRejectedAfterLineEndingNormalization() throws IOException {
        copyPack();
        rewriteLineEndings("\n");
        Path path = temp.resolve("fever_sample_20_evidence.jsonl");
        Files.writeString(path, Files.readString(path) + " ");
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    @Test
    void missingDirectoryFailsWithoutNetworkOrFallback() {
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    @Test
    void changedEvidenceChecksumIsRejected() throws IOException {
        copyPack();
        Files.writeString(temp.resolve("fever_sample_20_evidence.jsonl"), "{}\n");
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    @Test
    void changedGoldClaimIsRejectedEvenWithUpdatedChecksum() throws Exception {
        copyPack();
        mutateFirstRow("claim", "A substituted claim.");
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    @Test
    void reviewCaseCannotBeSilentlyAdmittedToScoring() throws Exception {
        copyPack();
        Path evidence = temp.resolve("fever_sample_20_evidence.jsonl");
        List<String> lines = Files.readAllLines(evidence);
        ObjectNode row = (ObjectNode) mapper.readTree(lines.get(0));
        row.put("eligible_for_evaluation", true);
        row.put("review_status", "READY");
        lines.set(0, mapper.writeValueAsString(row));
        Files.write(evidence, lines);
        updateEvidenceHash();
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    @Test
    void unsafeReferenceUrlIsRejected() throws Exception {
        copyPack();
        Path evidence = temp.resolve("fever_sample_20_evidence.jsonl");
        List<String> lines = Files.readAllLines(evidence);
        ObjectNode row = (ObjectNode) mapper.readTree(lines.get(0));
        ((ObjectNode) row.path("reference_passages").get(0)).put("source_url", "javascript:alert(1)");
        lines.set(0, mapper.writeValueAsString(row));
        Files.write(evidence, lines);
        updateEvidenceHash();
        assertThrows(IOException.class, () -> new FeverDatasetLoader(temp.toString()).load());
    }

    private Case sample(long id, String claim, String expected, boolean ready, String evidence) {
        return new Case(id, claim, expected, ready, ready ? "READY" : "CONTEXT_ONLY", "Review metadata",
                List.of(new Reference(evidence, "Reference", "https://en.wikipedia.org/w/index.php?oldid=1")));
    }

    private void copyPack() throws IOException {
        Path original = Path.of("..", "database", "FEVER");
        for (String name : List.of("fever_sample_20.jsonl", "fever_sample_20_evidence.jsonl",
                "fever_sample_20_evidence.manifest.json")) Files.copy(original.resolve(name), temp.resolve(name));
    }

    private void rewriteLineEndings(String newline) throws IOException {
        for (String name : List.of("fever_sample_20.jsonl", "fever_sample_20_evidence.jsonl")) {
            Path path = temp.resolve(name);
            Files.writeString(path, Files.readString(path).replace("\r\n", "\n").replace("\n", newline));
        }
    }

    private void assertEquivalentPack() throws IOException {
        Dataset expected = loader.load();
        Dataset actual = new FeverDatasetLoader(temp.toString()).load();
        assertEquals(expected, actual);
    }

    private void mutateFirstRow(String field, String value) throws Exception {
        Path evidence = temp.resolve("fever_sample_20_evidence.jsonl");
        List<String> lines = Files.readAllLines(evidence);
        ObjectNode row = (ObjectNode) mapper.readTree(lines.get(0));
        row.put(field, value);
        lines.set(0, mapper.writeValueAsString(row));
        Files.write(evidence, lines);
        updateEvidenceHash();
    }

    private void updateEvidenceHash() throws Exception {
        Path manifestPath = temp.resolve("fever_sample_20_evidence.manifest.json");
        ObjectNode manifest = (ObjectNode) mapper.readTree(Files.readAllBytes(manifestPath));
        manifest.put("evidence_sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(Files.readString(temp.resolve("fever_sample_20_evidence.jsonl"))
                        .replace("\r\n", "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        Files.writeString(manifestPath, mapper.writeValueAsString(manifest));
    }
}
