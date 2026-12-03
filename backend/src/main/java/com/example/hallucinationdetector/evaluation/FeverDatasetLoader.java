package com.example.hallucinationdetector.evaluation;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Loads the small, reviewed evaluation pack from disk. Never retrieves live evidence. */
@Component
public class FeverDatasetLoader {
    private static final Set<String> LABELS = Set.of("SUPPORTS", "REFUTES", "NOT ENOUGH INFO");
    private static final Set<String> REVIEW_STATUSES = Set.of(
            "CONTEXT_ONLY", "LABEL_REVIEW_REQUIRED", "ENTITY_REVIEW_REQUIRED");
    private final Path directory;
    private final ObjectMapper mapper = new ObjectMapper();

    public FeverDatasetLoader(@Value("${app.fever-data-directory:}") String configuredDirectory) {
        // Support starting in backend/ (normal setup) or in the repository root.
        directory = configuredDirectory.isBlank()
                ? (Files.isDirectory(Path.of("..", "database", "FEVER"))
                    ? Path.of("..", "database", "FEVER") : Path.of("database", "FEVER"))
                : Path.of(configuredDirectory);
    }

    /** Checks file integrity and original labels before admitting any row to scoring. */
    public Dataset load() throws IOException {
        try {
            JsonNode manifest = mapper.readTree(readSmallFile("fever_sample_20_evidence.manifest.json"));
            require(manifest.path("schema_version").asInt() == 1, "Unknown manifest format.");
            require("CRLF-to-LF".equals(manifest.path("checksum_normalization").asText()),
                    "Unknown evaluation checksum format.");
            byte[] original = readSmallFile("fever_sample_20.jsonl");
            byte[] enriched = readSmallFile("fever_sample_20_evidence.jsonl");
            String evidenceHash = sha256(enriched);
            require(sha256(original).equals(manifest.path("source_sha256").asText()),
                    "The original sample does not match its checksum.");
            require(evidenceHash.equals(manifest.path("evidence_sha256").asText()),
                    "The evidence file does not match its checksum.");

            Map<Long, JsonNode> originals = new HashMap<>();
            for (JsonNode row : parseLines(original)) {
                require(row.path("id").isIntegralNumber(), "Missing original record ID.");
                require(originals.put(row.path("id").asLong(), row) == null, "Duplicate original ID.");
            }
            List<Case> cases = new ArrayList<>();
            Set<Long> seen = new java.util.HashSet<>();
            for (JsonNode row : parseLines(enriched)) {
                long id = row.path("id").asLong(-1);
                JsonNode source = originals.get(id);
                String claim = requiredText(row, "claim");
                String label = requiredText(row, "label");
                String status = requiredText(row, "review_status");
                boolean eligible = row.path("eligible_for_evaluation").asBoolean();
                require(row.path("schema_version").asInt() == 1 && source != null && seen.add(id),
                        "Unknown format or invalid record ID.");
                require(LABELS.contains(label) && claim.equals(source.path("claim").asText())
                        && label.equals(source.path("label").asText())
                        && row.path("original_fever_evidence").equals(source.path("evidence")),
                        "An original claim, label or annotation was changed.");
                require(row.path("eligible_for_evaluation").isBoolean(), "Missing review decision.");
                require(eligible ? status.equals("READY") && !label.equals("NOT ENOUGH INFO")
                        : REVIEW_STATUSES.contains(status), "Invalid evaluation eligibility.");

                List<Reference> references = new ArrayList<>();
                JsonNode passages = row.path("reference_passages");
                require(passages.isArray() && !passages.isEmpty(), "Missing reference passages.");
                for (JsonNode passage : passages) {
                    String url = requiredText(passage, "source_url");
                    URI uri = URI.create(url);
                    require("https".equals(uri.getScheme()) && "en.wikipedia.org".equals(uri.getHost())
                            && uri.getUserInfo() == null && uri.getPort() == -1
                            && uri.getQuery() != null && uri.getQuery().matches(".*(?:^|&)oldid=\\d+(?:&.*)?$"),
                            "A reference must link to a pinned Wikipedia revision.");
                    require((eligible ? "verification_evidence" : "context_only")
                            .equals(passage.path("role").asText()), "Invalid reference role.");
                    references.add(new Reference(requiredText(passage, "text"),
                            requiredText(passage, "source_title"), url));
                }
                cases.add(new Case(id, claim, label, eligible, status,
                        requiredText(row, "review_note"), List.copyOf(references)));
            }
            int ready = (int) cases.stream().filter(Case::eligible).count();
            require(!cases.isEmpty() && seen.size() == originals.size()
                    && cases.size() == manifest.path("record_count").asInt()
                    && ready == manifest.path("ready_count").asInt()
                    && cases.size() - ready == manifest.path("review_required_count").asInt(),
                    "The dataset totals do not match the manifest.");
            return new Dataset(List.copyOf(cases), evidenceHash);
        } catch (IllegalArgumentException | tools.jackson.core.JacksonException e) {
            throw new IOException("The evaluation data could not be read or validated.", e);
        }
    }

    // Reads a local pack file only after checking the size limit.
    private byte[] readSmallFile(String filename) throws IOException {
        Path path = directory.resolve(filename);
        require(Files.size(path) <= 2_000_000, "Evaluation file exceeds the size limit.");
        return Files.readAllBytes(path);
    }

    // Reads one JSON record per nonblank line and rejects packs that exceed the row limit.
    private List<JsonNode> parseLines(byte[] content) throws IOException {
        List<JsonNode> rows = new ArrayList<>();
        for (String line : new String(content, java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
            if (!line.isBlank()) rows.add(mapper.readTree(line));
            require(rows.size() <= 1_000, "Too many evaluation records.");
        }
        return rows;
    }

    // Makes missing or blank required fields a validation failure instead of accepting partial data.
    private String requiredText(JsonNode row, String field) throws IOException {
        JsonNode value = row.path(field);
        require(value.isString() && !value.asText().isBlank(), "Missing text field: " + field);
        return value.asText();
    }

    /** Ignore Windows versus Unix line endings while checking every other byte unchanged. */
    private static String sha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < data.length; i++) {
                if (data[i] == '\r' && i + 1 < data.length && data[i + 1] == '\n') continue;
                digest.update(data[i]);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by Java.", e);
        }
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    /** Immutable data separates grading metadata from the evidence passed to the checker. */
    public record Reference(String text, String title, String url) { }
    public record Case(long id, String claim, String expected, boolean eligible,
                       String reviewStatus, String reviewNote, List<Reference> references) { }
    public record Dataset(List<Case> cases, String fingerprint) {
        public long readyCount() { return cases.stream().filter(Case::eligible).count(); }
        public long labelCount(String label) {
            return cases.stream().filter(row -> row.expected().equals(label)).count();
        }
    }
}
