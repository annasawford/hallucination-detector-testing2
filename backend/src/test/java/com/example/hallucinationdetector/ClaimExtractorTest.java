package com.example.hallucinationdetector;

import com.example.hallucinationdetector.claim.ClaimExtractor;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClaimExtractorTest {
    private final ClaimExtractor extractor = new ClaimExtractor();

    @Test void markdownHeadingsAreNotExtractedAsFacts() {
        assertEquals(List.of("A stack follows LIFO order."), extractor.extractClaims(
                "## How a stack works\nA stack follows LIFO order."));
    }

    @Test void codeIsSkippedAndProseAfterTheBlockIsKept() {
        assertEquals(List.of("A stack stores items.", "A pop operation removes an item."), extractor.extractClaims(
                "A stack stores items.\n```java\nint item = stack.pop();\n```\nA pop operation removes an item."));
    }

    @Test void tildeFencesAreRecognized() {
        assertEquals(List.of("A queue follows FIFO order."), extractor.extractClaims(
                "~~~python\nitem = queue.pop(0)\n~~~\nA queue follows FIFO order."));
    }

    @Test void closingFenceMustMatchItsOpeningCharacterAndLength() {
        assertEquals(List.of("A stack follows LIFO order."), extractor.extractClaims(
                "````text\n```\nThis text is still inside code.\n~~~\n````\nA stack follows LIFO order."));
    }

    @Test void regularListsInlineCodeAndLanguageNamesRemainAvailable() {
        assertEquals(List.of("C# is a programming language.", "The pop operation removes an item."),
                extractor.extractClaims("- **C#** is a programming language.\n1. The `pop` operation removes an item."));
    }

    @Test void blankInputAndUnclosedCodeBlocksAreHandled() {
        assertTrue(extractor.extractClaims(null).isEmpty());
        assertTrue(extractor.extractClaims("  \n\t").isEmpty());
        assertEquals(List.of("A stack stores items."), extractor.extractClaims(
                "A stack stores items.\n```java\nThis text is still code."));
    }
}
