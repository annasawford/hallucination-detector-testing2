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

@Controller
public class QuestionController {

    private static final Logger log =
            LoggerFactory.getLogger(QuestionController.class);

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

    @GetMapping("/")
    public String showForm(Model model) {

        model.addAttribute("testMode",
                testModeService.isEnabled());

        model.addAttribute("exampleQuestions",
                testModeService.getExampleQuestions());

        return "Html/index";
    }

    @PostMapping("/submit")
    public String submit(
            @RequestParam("question") String question,
            Model model,
            Authentication authentication) {

        boolean offline = testModeService.isEnabled();

        model.addAttribute("question", question);
        model.addAttribute("testMode", offline);

        model.addAttribute("exampleQuestions",
                testModeService.getExampleQuestions());

        if (question == null || question.isBlank()) {

            return showError(model,
                    "Please enter a question.");
        }

        question = question.trim();

        if (authentication == null
                || !authentication.isAuthenticated()) {

            throw new AccessDeniedException("Login required");
        }

        AppUser user = userRepository
                .findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new AccessDeniedException("User not found"));

        String answer;
        List<VerifiedClaim> claims;

        if (offline) {

            answer = testModeService.generateAnswer(question);

            if (answer == null) {

                return showError(model,
                        "This question is not available in offline mode. "
                        + "Try: What is Java? or What is an IPv4 address?");
            }

        } else {

            answer = llm.askLLM("""
                Answer in one to five short, standalone factual sentences.
                Put one claim in each sentence. Name the subject explicitly.
                Use plain text without headings, lists, examples, or code blocks.

                Question: %s
                """.formatted(question));

            if (isInvalidAnswer(answer)) {

                String fallbackAnswer =
                        testModeService.generateAnswer(question);

                if (fallbackAnswer == null) {

                    return showError(model,
                            "Gemini is currently unavailable. "
                            + "Try an offline demonstration question: "
                            + "What is Java? or What is an IPv4 address?");
                }

                answer = fallbackAnswer;
                offline = true;

                model.addAttribute("modeNotice",
                        "Gemini could not generate an answer. "
                        + "Offline demonstration mode was used instead.");
            }
        }

        List<String> extractedClaims =
                extractor.extractClaims(answer);

        if (offline) {

            claims = testModeService.verifyClaims(
                    question, extractedClaims);

        } else {

            claims = verifier.verify(question, extractedClaims);

            boolean verificationFailed = claims.stream()
                    .anyMatch(claim ->
                            "Unchecked".equalsIgnoreCase(
                                    claim.getLabel()));

            if (verificationFailed) {

                String fallbackAnswer =
                        testModeService.generateAnswer(question);

                if (fallbackAnswer != null) {

                    answer = fallbackAnswer;
                    offline = true;

                    extractedClaims =
                            extractor.extractClaims(answer);

                    claims = testModeService.verifyClaims(
                            question, extractedClaims);

                    model.addAttribute("modeNotice",
                            "Live verification was unsuccessful. "
                            + "Offline demonstration mode was used instead.");

                } else {

                    model.addAttribute("modeNotice",
                            "Some claims could not be verified. "
                            + "Unchecked claims are counted as unresolved.");
                }
            }
        }

        if (offline) {

            answer = "[OFFLINE TEST MODE - Predefined sample answer]\n\n"
                    + answer;

            if (!model.containsAttribute("modeNotice")) {

                model.addAttribute("modeNotice",
                        "This demonstration uses predefined answers "
                        + "and local reference evidence.");
            }
        }

        VerificationSummary summary =
                VerificationSummary.from(claims);

        model.addAttribute("answer", answer);
        model.addAttribute("claims", claims);
        model.addAttribute("summary", summary);
        model.addAttribute("testMode", offline);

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

    private boolean isInvalidAnswer(String answer) {

        return answer == null
                || answer.isBlank()
                || answer.startsWith("Error:");
    }

    private String showError(Model model, String message) {

        model.addAttribute("answer", message);
        model.addAttribute("claims", List.of());

        model.addAttribute("summary",
                VerificationSummary.from(List.of()));

        return "Html/results";
    }
}
