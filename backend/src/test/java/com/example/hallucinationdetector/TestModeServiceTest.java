package com.example.hallucinationdetector;

import com.example.hallucinationdetector.service.TestModeService;
import com.example.hallucinationdetector.claim.ClaimExtractor;
import com.example.hallucinationdetector.verification.VerifiedClaim;
import com.example.hallucinationdetector.verification.VerificationSummary;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Checks offline examples, mode changes and verification summaries. */
class TestModeServiceTest {
    private TestModeService service;
    private ClaimExtractor extractor;

    @BeforeEach
    void setup() {
        service = new TestModeService(false);
        extractor = new ClaimExtractor();
    }

    @Test
    void testModeCanBeEnabledAndDisabled() {
        assertFalse(service.isEnabled());

        service.setEnabled(true);
        assertTrue(service.isEnabled());

        service.setEnabled(false);
        assertFalse(service.isEnabled());
    }

    @Test
    void predefinedAnswersAreAvailable() {
        assertNotNull(service.generateAnswer("What is Java?"));

        assertNotNull(service.generateAnswer(
                "What is an IPv4 address?"));

        assertEquals(2, service.getExampleQuestions().size());
    }

    @Test
    void questionNormalizationWorks() {
        assertEquals(
                service.generateAnswer("What is Java?"),
                service.generateAnswer("  WHAT IS JAVA  "));
    }

    @Test
    void unsupportedQuestionsAreRejected() {
        assertNull(service.generateAnswer(
                "What is quantum computing?"));

        assertNull(service.generateAnswer(null));

        assertNull(service.generateAnswer(""));
    }

    @Test
    void javaQuestionProducesExpectedResults() {
        verifyExample("What is Java?");
    }

    @Test
    void ipv4QuestionProducesExpectedResults() {
        verifyExample("What is an IPv4 address?");
    }

    private void verifyExample(String question) {
        service.setEnabled(true);

        String answer = service.generateAnswer(question);

        assertNotNull(answer);

        List<String> extractedClaims =
                extractor.extractClaims(answer);

        assertEquals(3, extractedClaims.size());

        List<VerifiedClaim> results =
                service.verifyClaims(question, extractedClaims);

        assertEquals(3, results.size());

        assertEquals("Supported", results.get(0).getLabel());

        assertEquals("Contradicted", results.get(1).getLabel());

        assertEquals("Insufficient evidence",
                results.get(2).getLabel());

        VerificationSummary summary =
                VerificationSummary.from(results);

        assertEquals(1, summary.getSupported());
        assertEquals(1, summary.getContradicted());
        assertEquals(1, summary.getUnresolved());

        assertEquals(
                50.0, summary.getHallucinationScore(), 0.0001);

        assertEquals(
                50.0, summary.getAccuracyScore(), 0.0001);

        assertEquals(
                200.0 / 3,
                summary.getVerificationCoverage(),
                0.0001);

        for (VerifiedClaim claim : results) {
            assertTrue(claim.getExplanation()
                    .contains("Offline test mode"));
        }
    }
}
