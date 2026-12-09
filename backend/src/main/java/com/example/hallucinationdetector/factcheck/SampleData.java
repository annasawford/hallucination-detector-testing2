package com.example.hallucinationdetector.factcheck;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Loads the built-in trusted sentences used as evidence in offline mode. */
public final class SampleData {

    /** Classpath location of the file holding the trusted sentences. */
    public static final String SOURCES_FILE = "/sources.txt";

    /** Classpath location of the test data file. */
    public static final String TESTDATA_FILE = "/testdata.csv";

    /** Utility class: not meant to be instantiated. */
    private SampleData() {
    }

    /** Returns the trusted sentences the Fact Checker compares claims against. */
    public static List<String> getSources() {
        return readLines(SOURCES_FILE);
    }

    /**
     * Reads a classpath text file into a list of lines, skipping blank lines and
     * lines that start with "#". A missing, blank or unreadable path gives an empty list.
     */
    public static List<String> readLines(String resourcePath) {
        List<String> lines = new ArrayList<>();

        // Guard against a null or blank path instead of failing inside getResourceAsStream
        if (resourcePath == null || resourcePath.isBlank()) {
            System.getLogger(SampleData.class.getName())
                    .log(System.Logger.Level.WARNING, "No resource path was given");
            return lines;
        }
        try (InputStream in = SampleData.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                System.getLogger(SampleData.class.getName())
                        .log(System.Logger.Level.WARNING, "File not found: " + resourcePath);
                return lines;
            }
            // The reader is part of try-with-resources so it is always closed
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                boolean firstLine = true;
                while ((line = reader.readLine()) != null) {
                    // Some editors add an invisible byte-order mark to the start of a
                    // UTF-8 file; remove it so the first sentence is not corrupted
                    if (firstLine && line.startsWith("\uFEFF")) {
                        line = line.substring(1);
                    }
                    firstLine = false;

                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                        lines.add(trimmed);
                    }
                }
            }
        } catch (IOException e) {
            System.getLogger(SampleData.class.getName())
                    .log(System.Logger.Level.WARNING,
                            "Could not read " + resourcePath + ": " + e.getMessage());
        }
        return lines;
    }
}
