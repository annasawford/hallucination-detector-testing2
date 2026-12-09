package com.example.hallucinationdetector.controller;

import java.util.List;

import com.example.hallucinationdetector.claim.ClaimExtractor;
import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.service.TestModeService;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.VerificationSummary;
import com.example.hallucinationdetector.verification.VerifiedClaim;
import com.example.hallucinationdetector.verification.VerificationHistoryService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Handles question submissions, verification results and saved history. */
@Controller
public class QuestionController {
    private static final Logger log =
            LoggerFactory.getLogger(QuestionController.class);

    private static final int MAX_QUESTION_LENGTH = 1000;
    private static final int MAX_ANSWER_LENGTH = 10000;
    private static final int MAX_CLAIMS = 20;

    private final LLMClient llm;
    private final ClaimExtractor extractor;
    private final ClaimVerifier verifier;
    private final AppUserRepository userRepository;
    private final VerificationHistoryService historyService;
    private final TestModeService testModeService;

    public QuestionController(
            LLMClient llm,
            ClaimExtractor extractor,
            ClaimVerifier verifier,
            AppUserRepository userRepository,
            VerificationHistoryService historyService,
            TestModeService testModeService) {
        this.llm = llm;
        this.extractor = extractor;
        this.verifier = verifier;
        this.userRepository = userRepository;
        this.historyService = historyService;
        this.testModeService = testModeService;
    }

    /** Prepares the question form with the current mode and available offline examples. */
    @GetMapping("/")
    public String showForm(Model model) {
        model.addAttribute("testMode",
                testModeService.isEnabled());

        model.addAttribute("exampleQuestions",
                testModeService.getExampleQuestions());

        model.addAttribute("mode", "generate");
        model.addAttribute("question", "");
        model.addAttribute("manualAnswer", "");

        return "Html/index";
    }

    /** Runs the selected answer/verification flow, calculates its summary and saves owned history. */
    @PostMapping("/submit")
    public String submit(
            @RequestParam("question") String question,
            @RequestParam(value = "mode",
                    defaultValue = "generate") String mode,
            @RequestParam(value = "manualAnswer",
                    defaultValue = "") String manualAnswer,
            Model model,
            Authentication authentication) {
        boolean offline = testModeService.isEnabled();
        boolean manual = "manual".equalsIgnoreCase(mode);

        model.addAttribute("question", question);
        model.addAttribute("manualAnswer", manualAnswer);
        model.addAttribute("mode",
                manual && !offline ? "manual" : "generate");

        model.addAttribute("testMode", offline);

        model.addAttribute("exampleQuestions",
                testModeService.getExampleQuestions());

        // Resolve the signed-in account before processing or saving a question.
        if (authentication == null
                || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Login required");
        }

        AppUser user = userRepository
                .findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new AccessDeniedException("User not found"));

        // Validate the selected mode.
        if (!manual && !"generate".equalsIgnoreCase(mode)) {
            return showError(model,
                    "Invalid verification mode.");
        }

        // Offline Test Mode takes priority when enabled by an admin.
        if (offline && manual) {
            return showError(model,
                    "Offline Test Mode is currently active. "
                    + "Please enter an available demonstration question.");
        }

        // Validate the question.
        if (question == null || question.isBlank()) {
            return showError(model,
                    "Please enter a question.");
        }

        question = question.trim();

        if (question.length() > MAX_QUESTION_LENGTH) {
            return showError(model,
                    "Questions cannot exceed "
                    + MAX_QUESTION_LENGTH + " characters.");
        }

        String answer;
        List<VerifiedClaim> claims;

        // Offline Test Mode
        if (offline) {
            answer = testModeService.generateAnswer(question);

            if (answer == null) {
                return showError(model,
                        "This question is not available in offline mode. "
                        + "Try: What is Java? or What is an IPv4 address?");
            }

        // Manual Mode
        } else if (manual) {
            if (manualAnswer == null || manualAnswer.isBlank()) {
                return showError(model,
                        "Please enter an AI-generated answer.");
            }

            answer = manualAnswer.trim();

        // Generate Mode
        } else {
            answer = llm.askLLM("""
                Answer in one to five short, standalone factual sentences.
                Put one claim in each sentence. Name the subject explicitly.
                Use plain text without headings, lists, examples, or code blocks.

                Question: %s
                """.formatted(question));

            // Automatically switch to Manual Mode if Gemini fails.
            if (isInvalidAnswer(answer)) {
                model.addAttribute("mode", "manual");

                model.addAttribute("question", question);

                return showError(model,
                        "Gemini is currently unavailable. "
                        + "The application has switched to Manual Mode. "
                        + "Please paste an AI-generated answer to continue.");
            }
        }

        // Validate answer length.
        if (answer.length() > MAX_ANSWER_LENGTH) {
            return showError(model,
                    "Answers cannot exceed "
                    + MAX_ANSWER_LENGTH + " characters.");
        }

        // Extract individual factual claims.
        List<String> extractedClaims =
                extractor.extractClaims(answer);

        if (extractedClaims.isEmpty()) {
            return showError(model,
                    "No factual claims could be extracted from the answer.");
        }

        if (extractedClaims.size() > MAX_CLAIMS) {
            return showError(model,
                    "Answers cannot contain more than "
                    + MAX_CLAIMS + " extracted claims. "
                    + "Please provide a shorter answer.");
        }

        // Determine which verification method to use.
        String verificationMethod;

        if (offline) {
            claims = testModeService.verifyClaims(
                    question, extractedClaims);

            verificationMethod = "FactChecker - Local Evidence";
        } else if (manual) {
            // Manual Mode uses live Wikipedia evidence and FactChecker.
            claims = verifier.verifyWithFactChecker(
                    question, extractedClaims);

            verificationMethod = "FactChecker - Wikipedia";

            model.addAttribute("modeNotice",
                    "Manual Mode was used. Claims were verified "
                    + "using FactChecker and live Wikipedia evidence.");
        } else {
            // Generate Mode normally uses Gemini for verification.
            claims = verifier.verify(question, extractedClaims);

            verificationMethod = "Gemini - Wikipedia";

            boolean verificationFailed = claims.stream()
                    .anyMatch(claim ->
                            "Unchecked".equalsIgnoreCase(
                                    claim.getLabel()));

            // Fall back to FactChecker if Gemini verification fails.
            if (verificationFailed) {
                claims = verifier.verifyWithFactChecker(
                        question, extractedClaims);

                verificationMethod = "FactChecker - Wikipedia";

                model.addAttribute("modeNotice",
                        "Gemini verification was unavailable or returned "
                        + "an invalid response. The application used "
                        + "FactChecker and Wikipedia evidence instead.");
            }
        }

        // Keep predefined answers distinguishable from generated answers.
        if (offline) {
            answer = "[OFFLINE TEST MODE - Predefined sample answer]\n\n"
                    + answer;

            model.addAttribute("modeNotice",
                    "This demonstration uses predefined answers "
                    + "and local reference evidence.");
        }

        // Summarize the verdicts shown on the results page.
        VerificationSummary summary =
                VerificationSummary.from(claims);

        model.addAttribute("answer", answer);
        model.addAttribute("claims", claims);
        model.addAttribute("summary", summary);
        model.addAttribute("testMode", offline);
        model.addAttribute("manualMode", manual);
        model.addAttribute("verificationMethod", verificationMethod);

        // A history failure should not hide a completed verification result.
        try {
            boolean detailsSaved = historyService.save(
                    question, answer, user, claims);

            if (!detailsSaved) {
                model.addAttribute("notice",
                        "Question and scores saved to history, "
                        + "but claim details could not be saved.");
            }
        } catch (RuntimeException ex) {
            log.error("Failed to save question to user history", ex);

            model.addAttribute("notice",
                    "Verification completed, but the question "
                    + "could not be saved to history.");
        }

        return "Html/results";
    }

    // Determines whether Gemini returned an invalid response.
    private boolean isInvalidAnswer(String answer) {
        return answer == null
                || answer.isBlank()
                || answer.startsWith("Error:");
    }

    // Returns the user to the question form with an error message.
    private String showError(Model model, String message) {
        model.addAttribute("formError", message);

        return "Html/index";
    }
}
