package com.example.hallucinationdetector;

import com.example.hallucinationdetector.factcheck.FactChecker;
import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.WikipediaClient;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Checks the limited negation guard without requiring a natural-language parser. */
class FactCheckerNegationTest {
    private final FactChecker checker = new FactChecker();

    @Test void differingNegationCannotBeSupportedByWordOverlap() {
        for (String negative : List.of("Java is not a programming language.",
                "Java is never a programming language.", "Java is neither a programming language nor a database.")) {
            assertEquals("unsupported", checker.verifyClaim(negative, List.of("Java is a programming language.")).label());
            assertEquals("unsupported", checker.verifyClaim("Java is a programming language.", List.of(negative)).label());
        }
        assertTrue(checker.tokenize("Java is not a database.").contains("not"));
    }

    @Test void contractionsPreserveNegation() {
        for (String contraction : List.of("isn't", "isn\u2019t"))
            assertEquals("unsupported", checker.verifyClaim("Java " + contraction + " a programming language.",
                    List.of("Java is a programming language.")).label());
        assertTrue(checker.tokenize("A processor doesn't store instructions.").contains("not"));
        assertTrue(checker.tokenize("It can't run.").contains("not"));
        assertTrue(checker.tokenize("It won't run.").contains("not"));
    }

    @Test void matchingNegationStillAllowsMatchingStatements() {
        assertEquals("supported", checker.verifyClaim("Java is not a database.", List.of("Java is not a database.")).label());
        assertEquals("supported", checker.verifyClaim("Java isn't a database.", List.of("Java is not a database.")).label());
    }

    @Test void existingPositiveAndNumericBehaviourIsPreserved() {
        assertEquals("supported", checker.verifyClaim("Java had its first release in 1995.", List.of("Java was first released in 1995.")).label());
        assertEquals("contradicted", checker.verifyClaim("Java was first released in 2010.", List.of("Java was first released in 1995.")).label());
        assertEquals("supported", checker.verifyClaim("An IPv4 address is 32 bits long.", List.of("An IPv4 address contains 32 bits.")).label());
    }

    @Test void emptyOrMissingReferencesDoNotCrash() {
        assertEquals("unsupported", checker.verifyClaim("Java is a language.", Arrays.asList(null, "", "  ")).label());
        assertEquals("unsupported", checker.verifyClaim("Java is a language.", null).label());
        assertEquals("unsupported", checker.verifyClaim(null, List.of("A reference.")).label());
    }

    @Test void manualVerificationUsesTheGuardAndPreservesTheSource() {
        var wikipedia = mock(WikipediaClient.class);
        var llm = mock(LLMClient.class);
        String claim = "Java is not a programming language.";
        String url = "https://en.wikipedia.org/wiki/Java_(programming_language)";
        when(wikipedia.search(claim)).thenReturn(List.of(new WikipediaClient.Passage("Java", "Java is a programming language.", url, 1)));
        var result = new ClaimVerifier(wikipedia, llm).verifyWithFactChecker("", List.of(claim)).get(0);
        assertEquals("Insufficient evidence", result.getLabel());
        assertEquals(url, result.getSource());
        verifyNoInteractions(llm);
    }
}
