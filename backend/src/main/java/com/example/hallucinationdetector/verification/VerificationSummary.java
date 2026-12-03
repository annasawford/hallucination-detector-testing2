package com.example.hallucinationdetector.verification;

import java.util.List;
/** Calculates the result percentages, excluding unresolved claims from hallucination and accuracy scores. */
public class VerificationSummary {

    private final int supported;
    private final int contradicted;
    private final int unresolved;

    private VerificationSummary(int supported, int contradicted, int unresolved) {
        this.supported = supported;
        this.contradicted = contradicted;
        this.unresolved = unresolved;
    }

    /** Rebuild a summary from stored claim verdict counts. */
    public static VerificationSummary fromCounts(int supported, int contradicted, int unresolved) {
        return new VerificationSummary(supported, contradicted, unresolved);
    }

    /** Counts verdicts; any label other than Supported or Contradicted is unresolved. */
    public static VerificationSummary from(List<VerifiedClaim> claims) {
        int supported = 0;
        int contradicted = 0;
        int unresolved = 0;

        for (VerifiedClaim claim : claims) {
            switch (claim.getLabel()) {
                case "Supported" -> supported++;
                case "Contradicted" -> contradicted++;
                default -> unresolved++;
            }
        }

        return new VerificationSummary(supported, contradicted, unresolved);
    }

    public int getSupported() {
        return supported;
    }

    public int getContradicted() {
        return contradicted;
    }

    public int getUnresolved() {
        return unresolved;
    }

    /** Includes supported, contradicted and unresolved claims in the total. */
    public int getTotalClaims() {
        return supported + contradicted + unresolved;
    }

    /** Returns the resolved count used as the denominator for hallucination and accuracy scores. */
    public int getVerifiedClaims() {
        return supported + contradicted;
    }

    /** Contradicted / resolved * 100; null means no claims received a definite verdict. */
    public Double getHallucinationScore() {
        int verified = getVerifiedClaims();

        if (verified == 0) {
            return null;
        }

        return (contradicted * 100.0) / verified;
    }

    /** Resolved / all claims * 100; an answer with no claims has zero coverage. */
    public double getVerificationCoverage() {
        int total = getTotalClaims();

        if (total == 0) {
            return 0.0;
        }

        return (getVerifiedClaims() * 100.0) / total;
    }

    /** Supported / resolved * 100; this measures evidence agreement, not guaranteed factual accuracy. */
    public Double getAccuracyScore() {
        Double hallucinationScore = getHallucinationScore();

        if (hallucinationScore == null) {
            return null;
        }

        return 100.0 - hallucinationScore;
    }
}
