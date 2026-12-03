package com.example.hallucinationdetector.detector;

import com.example.hallucinationdetector.factcheck.VerificationResult;

/** Decides whether a fact-check result counts as a hallucination. */
public class HallucinationDetector {
    public boolean isHallucination(VerificationResult result) {
        if ("contradicted".equalsIgnoreCase(result.label())) return true;
        if ("unsupported".equalsIgnoreCase(result.label())) return true;
        return result.score < 0.5;
    }
}
