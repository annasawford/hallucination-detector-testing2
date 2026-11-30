package com.example.hallucinationdetector.service;

import com.example.hallucinationdetector.model.ClaimResult;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Tests database consistency without requiring PostgreSQL or Gemini.
class DatabaseRecordServiceTest {

    private SavedQueryRepository queries;
    private ClaimResultRepository claims;
    private DatabaseRecordService service;
    private SavedQuery query;

    // Creates simulated database records before each test.
    @BeforeEach
    void setup() {

        queries = mock(SavedQueryRepository.class);
        claims = mock(ClaimResultRepository.class);

        service = new DatabaseRecordService(queries, claims);

        query = spy(new SavedQuery(
                "Original question", "Original answer"));

        when(query.getId()).thenReturn(1L);

        query.setSupportedClaims(1);
        query.setContradictedClaims(1);
        query.setUnresolvedClaims(0);

        query.setHallucinationScore(50.0);
        query.setAccuracyScore(50.0);
        query.setVerificationCoverage(100.0);

        when(queries.findById(1L))
                .thenReturn(Optional.of(query));
    }

    // Tests whether editing an answer clears outdated verification.
    @Test
    void changedAnswerClearsOldClaimsAndSummary() {

        assertTrue(service.updateSavedQuery(
                1L, "Original question", "Edited answer"));

        verify(claims).deleteForQuestion(1L);

        assertEquals("Edited answer", query.getAnswer());

        assertNoScores();

        verify(queries).saveAndFlush(query);
    }

    // Tests whether editing a question clears outdated verification.
    @Test
    void changedQuestionAlsoInvalidatesVerification() {

        assertTrue(service.updateSavedQuery(
                1L, "Different question", "Original answer"));

        verify(claims).deleteForQuestion(1L);

        assertNoScores();
    }

    // Tests whether unchanged content preserves existing results.
    @Test
    void unchangedContentPreservesResults() {

        assertFalse(service.updateSavedQuery(
                1L, "Original question", "Original answer"));

        verifyNoInteractions(claims);

        assertEquals(
                50.0,
                query.getHallucinationScore().doubleValue());
    }

    // Tests whether changing a verdict recalculates saved scores.
    @Test
    void editedVerdictRecalculatesScores() {

        ClaimResult first = new ClaimResult(
                query, "First", "Supported", "source", "reason");

        ClaimResult second = new ClaimResult(
                query, "Second", "Contradicted", null, null);

        ClaimResult third = new ClaimResult(
                query, "Third", "Insufficient evidence", null, null);

        when(claims.findById(2L))
                .thenReturn(Optional.of(second));

        when(claims.findBySavedQuery_IdOrderByIdAsc(1L))
                .thenReturn(List.of(first, second, third));

        service.updateClaimResult(
                2L, "Second", "Supported",
                "source", "corrected reason");

        assertEquals("Supported", second.getVerdict());

        assertTrue(second.getExplanation()
                .startsWith("Manually edited"));

        assertEquals(
                2, query.getSupportedClaims().intValue());

        assertEquals(
                0.0, query.getHallucinationScore().doubleValue());

        assertEquals(
                100.0, query.getAccuracyScore().doubleValue());

        assertEquals(
                200.0 / 3,
                query.getVerificationCoverage(),
                0.0001);
    }

    // Tests whether deleting the final claim clears saved scores.
    @Test
    void deletingLastClaimClearsLegacyFallbackCounts() {

        ClaimResult claim = new ClaimResult(
                query, "Claim", "Supported", null, null);

        when(claims.findById(2L))
                .thenReturn(Optional.of(claim));

        when(claims.findBySavedQuery_IdOrderByIdAsc(1L))
                .thenReturn(List.of());

        service.deleteClaimResult(2L);

        verify(claims).delete(claim);

        assertNoScores();
    }

    // Tests whether invalid verdicts are rejected.
    @Test
    void invalidVerdictRejectedWithoutSaving() {

        ClaimResult claim = new ClaimResult(
                query, "Claim", "Supported", null, null);

        when(claims.findById(2L))
                .thenReturn(Optional.of(claim));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateClaimResult(
                        2L, "Claim",
                        "Made up verdict", null, null));

        verify(claims, never()).saveAndFlush(any());

        assertEquals("Supported", claim.getVerdict());
    }

    // Confirms that all previous verification statistics are cleared.
    private void assertNoScores() {

        assertEquals(
                0, query.getSupportedClaims().intValue());

        assertEquals(
                0, query.getContradictedClaims().intValue());

        assertEquals(
                0, query.getUnresolvedClaims().intValue());

        assertNull(query.getHallucinationScore());
        assertNull(query.getAccuracyScore());
        assertNull(query.getVerificationCoverage());
    }
}
