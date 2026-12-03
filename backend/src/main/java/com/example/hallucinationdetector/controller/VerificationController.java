package com.example.hallucinationdetector.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import com.example.hallucinationdetector.claim.ClaimExtractor;
import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.TopicValidator;
import com.example.hallucinationdetector.verification.VerificationSummary;
import com.example.hallucinationdetector.verification.VerifiedClaim;
/** Older single-field verification page (/verify). */
@Controller
public class VerificationController {
    /** Old bookmarks open the supported question form. */
    @GetMapping("/verify")
    public String form() {
        return "redirect:/";
    }

    /** Preserve POST parameters and reuse /submit's validation, modes and history persistence. */
    @PostMapping("/verify")
    public String verify() {
        return "forward:/submit";
    }
}
