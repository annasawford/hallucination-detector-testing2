package com.example.hallucinationdetector.service;

import com.example.hallucinationdetector.model.ClaimResult;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.verification.VerificationSummary;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Handles admin edits and deletes, and keeps the saved scores correct afterwards. */
@Service
public class DatabaseRecordService {
    private static final Set<String> VERDICTS = Set.of(
            "Supported", "Contradicted",
            "Insufficient evidence", "Unchecked", "Unresolved");

    private static final String MANUAL_NOTE =
            "Manually edited by database administrator.";

    private final SavedQueryRepository queries;
    private final ClaimResultRepository claims;

    public DatabaseRecordService(SavedQueryRepository queries,
                                 ClaimResultRepository claims) {
        this.queries = queries;
        this.claims = claims;
    }

    /**
     * Clears stale claims and scores when the question or answer changes; returns false for an
     * unchanged record.
     */
    @Transactional
    public boolean updateSavedQuery(Long id, String question, String answer) {
        SavedQuery query = queries.findById(id).orElseThrow(
                () -> new IllegalArgumentException("Saved query not found."));

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question cannot be empty.");
        }

        question = question.trim();
        answer = answer == null || answer.isEmpty() ? null : answer;

        String oldAnswer = query.getAnswer();
        oldAnswer = oldAnswer == null || oldAnswer.isEmpty()
                ? null : oldAnswer;

        if (Objects.equals(question, query.getQuestion())
                && Objects.equals(answer, oldAnswer)) {
            return false;
        }

        claims.deleteForQuestion(id);

        query.setQuestion(question);
        query.setAnswer(answer);

        storeSummary(query, VerificationSummary.fromCounts(0, 0, 0));

        return true;
    }

    /** Validates an admin claim edit, marks it as manual and recalculates the parent question's scores. */
    @Transactional
    public void updateClaimResult(Long id, String claimText, String verdict,
                                  String evidenceSource, String explanation) {
        ClaimResult claim = requireClaim(id);

        if (claimText == null || claimText.isBlank()) {
            throw new IllegalArgumentException("Claim text cannot be empty.");
        }

        if (verdict == null || !VERDICTS.contains(verdict)) {
            throw new IllegalArgumentException("Invalid claim verdict.");
        }

        claimText = claimText.trim();
        evidenceSource = optionalText(evidenceSource);
        explanation = optionalText(explanation);

        if (Objects.equals(claim.getClaimText(), claimText)
                && Objects.equals(claim.getVerdict(), verdict)
                && Objects.equals(optionalText(claim.getEvidenceSource()), evidenceSource)
                && Objects.equals(optionalText(claim.getExplanation()), explanation)) {
            return;
        }

        if (explanation == null) {
            explanation = MANUAL_NOTE;
        } else if (!explanation.startsWith(MANUAL_NOTE)) {
            explanation = MANUAL_NOTE + " " + explanation;
        }

        claim.updateDetails(claimText, verdict, evidenceSource, explanation);

        claims.saveAndFlush(claim);

        refreshSummary(claim.getSavedQuery());
    }

    /** Deletes one claim and refreshes its parent's summary in the same transaction. */
    @Transactional
    public void deleteClaimResult(Long id) {
        ClaimResult claim = requireClaim(id);
        SavedQuery query = claim.getSavedQuery();

        claims.delete(claim);
        claims.flush();

        refreshSummary(query);
    }

    // Gives the controller a readable validation error when a requested claim no longer exists.
    private ClaimResult requireClaim(Long id) {
        return claims.findById(id).orElseThrow(
                () -> new IllegalArgumentException("Claim result not found."));
    }

    // Stores blank optional fields consistently as null.
    private static String optionalText(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    // Recounts the remaining stored verdicts after a claim edit or deletion.
    private void refreshSummary(SavedQuery query) {
        int supported = 0;
        int contradicted = 0;
        int unresolved = 0;

        for (ClaimResult claim :
                claims.findBySavedQuery_IdOrderByIdAsc(query.getId())) {
            if ("Supported".equalsIgnoreCase(claim.getVerdict())) {
                supported++;
            } else if ("Contradicted".equalsIgnoreCase(claim.getVerdict())) {
                contradicted++;
            } else {
                unresolved++;
            }
        }

        storeSummary(query,
                VerificationSummary.fromCounts(
                        supported, contradicted, unresolved));
    }

    // Saves matching counts and percentages; no remaining claims leaves stored coverage unknown.
    private void storeSummary(SavedQuery query, VerificationSummary summary) {
        query.setSupportedClaims(summary.getSupported());
        query.setContradictedClaims(summary.getContradicted());
        query.setUnresolvedClaims(summary.getUnresolved());

        query.setHallucinationScore(summary.getHallucinationScore());
        query.setAccuracyScore(summary.getAccuracyScore());

        query.setVerificationCoverage(
                summary.getTotalClaims() == 0
                        ? null : summary.getVerificationCoverage());

        queries.saveAndFlush(query);
    }
}
