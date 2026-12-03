package com.example.hallucinationdetector.service;

import com.example.hallucinationdetector.factcheck.FactChecker;
import com.example.hallucinationdetector.factcheck.VerificationResult;
import com.example.hallucinationdetector.verification.VerifiedClaim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
/** Offline mode: uses built-in answers and evidence so the app works without Gemini or internet. */

@Service
public class TestModeService {

    private volatile boolean enabled;

    private final FactChecker factChecker = new FactChecker();

    private record DemoCase(String answer, List<String> evidence) {
    }

    // Samples contain true, false and unsupported statements so all verdicts can be demonstrated.
    private static final Map<String, DemoCase> DEMO_CASES = Map.of(

        "what is java",
        new DemoCase(
            "Java is an object-oriented programming language. "
            + "Java was first released in 2010. "
            + "Java runs on every computer in the world.",

            List.of(
                "Java is an object-oriented programming language.",
                "Java was first released in 1995."
            )
        ),

        "what is an ipv4 address",
        new DemoCase(
            "An IPv4 address contains 32 bits. "
            + "An IPv4 address contains 64 bits. "
            + "IPv4 guarantees perfect security for every network.",

            List.of(
                "An IPv4 address contains 32 bits."
            )
        )
    );

    public TestModeService(
            @Value("${app.test-mode:false}") boolean enabled) {

        this.enabled = enabled;
    }

    public boolean isEnabled() {

        return enabled;
    }

    /** Changes the running mode; restarting restores the configured default. */
    public void setEnabled(boolean enabled) {

        this.enabled = enabled;
    }

    /** Supplies the exact questions offered by the predefined offline examples. */
    public List<String> getExampleQuestions() {

        return List.of(
            "What is Java?",
            "What is an IPv4 address?"
        );
    }

    /** Returns a prepared answer for a matching demo question, or null for an unknown question. */
    public String generateAnswer(String question) {

        DemoCase demo = DEMO_CASES.get(
                normalizeQuestion(question));

        if (demo == null) {
            return null;
        }

        return demo.answer();
    }

    /** Calculates verdicts with the Java checker and local evidence, without any external API calls. */
    public List<VerifiedClaim> verifyClaims(
            String question, List<String> claims) {

        List<VerifiedClaim> results = new ArrayList<>();

        DemoCase demo = DEMO_CASES.get(
                normalizeQuestion(question));

        if (demo == null || claims == null) {
            return results;
        }

        for (String claim : claims) {

            VerificationResult result =
                    factChecker.verifyClaim(
                            claim, demo.evidence());

            String verdict = switch (result.label()) {

                case FactChecker.SUPPORTED -> "Supported";

                case FactChecker.CONTRADICTED -> "Contradicted";

                default -> "Insufficient evidence";
            };

            String explanation =
                    "Offline test mode: evaluated using local "
                    + "reference evidence and word overlap. "
                    + "Matching evidence: " + result.bestSource;

            results.add(new VerifiedClaim(
                    claim,
                    verdict,
                    null,
                    explanation,
                    0.0
            ));
        }

        return results;
    }

    // Allows differences in case, punctuation and spacing when looking up a demo question.
    private String normalizeQuestion(String question) {

        if (question == null) {
            return "";
        }

        return question.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
