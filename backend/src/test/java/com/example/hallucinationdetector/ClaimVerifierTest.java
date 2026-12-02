package com.example.hallucinationdetector;

import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.VerifiedClaim;
import com.example.hallucinationdetector.verification.WikipediaClient;
import com.example.hallucinationdetector.verification.WikipediaClient.Passage;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClaimVerifierTest {

    private WikipediaClient wikipedia;
    private LLMClient llm;
    private ClaimVerifier verifier;

    private static final String SOURCE =
            "https://en.wikipedia.org/wiki/Java_(programming_language)";

    @BeforeEach
    void setup() {

        wikipedia = mock(WikipediaClient.class);
        llm = mock(LLMClient.class);

        verifier = new ClaimVerifier(wikipedia, llm);

        when(wikipedia.search(anyString()))
                .thenReturn(List.of());
    }

    // Tests whether matching Wikipedia evidence supports a claim.
    @Test
    void matchingEvidenceSupportsClaim() {

        String claim =
                "Java was first released in 1995.";

        when(wikipedia.search(claim))
                .thenReturn(List.of(new Passage(
                        "Java",
                        "Java was first released in 1995.",
                        SOURCE, 1)));

        List<VerifiedClaim> results =
                verifier.verifyWithFactChecker(
                        "What is Java?", List.of(claim));

        assertEquals(1, results.size());

        assertEquals("Supported",
                results.get(0).getLabel());

        assertEquals(SOURCE,
                results.get(0).getSource());

        verifyNoInteractions(llm);
    }

    // Tests numerical contradictions using Wikipedia evidence.
    @Test
    void conflictingNumbersContradictClaim() {

        String claim =
                "Java was first released in 2010.";

        when(wikipedia.search(claim))
                .thenReturn(List.of(new Passage(
                        "Java",
                        "Java was first released in 1995.",
                        SOURCE, 1)));

        List<VerifiedClaim> results =
                verifier.verifyWithFactChecker(
                        "What is Java?", List.of(claim));

        assertEquals("Contradicted",
                results.get(0).getLabel());

        verifyNoInteractions(llm);
    }

    // Tests whether unrelated evidence produces an unresolved verdict.
    @Test
    void unrelatedEvidenceIsInsufficient() {

        String claim =
                "Java runs on every computer in the world.";

        when(wikipedia.search(claim))
                .thenReturn(List.of(new Passage(
                        "Java",
                        "Java was first released in 1995.",
                        SOURCE, 1)));

        List<VerifiedClaim> results =
                verifier.verifyWithFactChecker(
                        "What is Java?", List.of(claim));

        assertEquals("Insufficient evidence",
                results.get(0).getLabel());

        verifyNoInteractions(llm);
    }

    // Tests behavior when Wikipedia returns no evidence.
    @Test
    void missingEvidenceIsHandled() {

        List<VerifiedClaim> results =
                verifier.verifyWithFactChecker(
                        "What is Java?",
                        List.of("Java is a programming language."));

        assertEquals("Insufficient evidence",
                results.get(0).getLabel());

        assertNull(results.get(0).getSource());

        verifyNoInteractions(llm);
    }

    // Tests whether duplicate claims reuse cached Wikipedia results.
    @Test
    void duplicateClaimsReuseWikipediaSearch() {

        String claim =
                "Java was first released in 1995.";

        when(wikipedia.search(claim))
                .thenReturn(List.of(new Passage(
                        "Java",
                        "Java was first released in 1995.",
                        SOURCE, 1)));

        List<VerifiedClaim> results =
                verifier.verifyWithFactChecker(
                        "What is Java?",
                        List.of(claim, claim));

        assertEquals(2, results.size());

        assertEquals("Supported",
                results.get(0).getLabel());

        assertEquals("Supported",
                results.get(1).getLabel());

        verify(wikipedia, times(1)).search(claim);

        verifyNoInteractions(llm);
    }
}
